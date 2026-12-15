package dev.aetherfall.resourceprobe;

import com.google.gson.GsonBuilder;
import com.google.gson.JsonParser;
import java.io.*;
import java.nio.file.*;
import java.security.MessageDigest;
import java.util.*;
import java.util.zip.*;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.packs.*;
import net.minecraft.server.packs.resources.IoSupplier;
import org.embeddedt.modernfix.resources.ZipPackIndex;

/** Standalone library comparison. Does not invoke Minecraft Bootstrap, FML, GLFW or a server. */
public final class ZipIndexProbe {
    private record Query(PackType type,String namespace,String prefix,String packPrefix) {}
    private record Found(ResourceLocation id,IoSupplier<InputStream> stream) {}
    private static volatile long blackhole;

    public static void main(String[] args) throws Exception {
        if(args.length<2)throw new IllegalArgumentException("Usage: <report.json> <resource.zip> [resource.zip...]");
        var reports=new ArrayList<Map<String,Object>>();
        for(int i=1;i<args.length;i++)reports.add(compare(Path.of(args[i])));
        var out=new LinkedHashMap<String,Object>();
        out.put("scope","Pure ModernFix ZipPackIndex versus vanilla ZIP enumeration; no Minecraft application started");
        out.put("java",System.getProperty("java.version"));out.put("processors",Runtime.getRuntime().availableProcessors());
        out.put("results",reports);out.put("safe_adapter_equivalence_passed",true);
        Files.writeString(Path.of(args[0]),new GsonBuilder().setPrettyPrinting().create().toJson(out));
        System.out.println("ZIP_INDEX_PROBE_PASSED "+Path.of(args[0]).toAbsolutePath());
    }

    private static Map<String,Object> compare(Path file) throws Exception {
        var report=new LinkedHashMap<String,Object>();report.put("file",file.toAbsolutePath().toString());
        try(var zip=new ZipFile(file.toFile())) {
            long start=System.nanoTime();var index=new ZipPackIndex(file);long buildDone=System.nanoTime();
            report.put("index_build_ms",(buildDone-start)/1e6);report.put("zip_entries",zip.size());
            var queries=new ArrayList<Query>();
            var roots=activeRoots(zip);report.put("active_roots_format_34",roots);
            for(String packPrefix:roots)for(PackType type:PackType.values()) {
                Set<String> expected=vanillaNamespaces(zip,type,packPrefix);
                if(packPrefix.isEmpty()&&!expected.equals(index.getNamespaces(type)))throw new AssertionError("Namespace mismatch "+type);
                var names=new TreeSet<>(expected);names.add("aetherfall_missing_namespace");
                for(String ns:names)for(String prefix:List.of("","textures","textures/block","models","models/block","blockstates","lang","sounds","aetherfall_missing_path"))queries.add(new Query(type,ns,prefix,packPrefix));
            }
            if(queries.size()>512)throw new IllegalStateException("Private probe cap exceeded: "+queries.size()+" queries");
            var nativeBoundaryDifferences=new ArrayList<Map<String,Object>>();
            for(Query q:queries)if(q.packPrefix.isEmpty()&&q.prefix.isEmpty()) {
                int baseline=vanilla(zip,q).size();var raw=new ArrayList<Found>();index.listResources(q.type,q.namespace,q.prefix,zip,(id,stream)->raw.add(new Found(id,stream)));
                if(baseline!=raw.size())nativeBoundaryDifferences.add(Map.of("namespace",q.namespace,"type",q.type.toString(),"path",q.prefix,"vanilla_count",baseline,"native_index_count",raw.size()));
            }
            report.put("native_index_empty_path_differences",nativeBoundaryDifferences);
            report.put("native_index_overlay_support",false);
            report.put("adapter_policy","Use native ZipPackIndex only for packPrefix empty AND requested path nonempty; preserve vanilla for overlays and empty-path calls");
            long resources=0;var streamChecks=new TreeMap<String,String>();
            for(Query q:queries) {
                List<Found> vanilla=vanilla(zip,q),cached=indexed(zip,index,q);
                var a=vanilla.stream().map(f->f.id.toString()).sorted().toList();
                var b=cached.stream().map(f->f.id.toString()).sorted().toList();
                if(!a.equals(b))throw new AssertionError("Listing mismatch "+q+": "+a.size()+" / "+b.size());
                resources+=a.size();
                if(streamChecks.size()<32) {
                    var actualById=new HashMap<ResourceLocation,Found>();for(Found f:cached)actualById.put(f.id,f);
                    for(Found f:vanilla) {
                        String key=q.type.getDirectory()+"/"+f.id;
                        if(streamChecks.containsKey(key))continue;
                        String va=hash(f.stream),vb=hash(actualById.get(f.id).stream);
                        if(!va.equals(vb))throw new AssertionError("Stream mismatch "+key);
                        streamChecks.put(key,va);
                        if(streamChecks.size()>=32)break;
                    }
                }
            }
            // Small, capped standalone benchmark. Correctness is checked before timing.
            var vanillaMs=new ArrayList<Double>();var indexedMs=new ArrayList<Double>();
            for(int round=0;round<3;round++) {
                long before=System.nanoTime();for(Query q:queries)blackhole+=vanilla(zip,q).size();long middle=System.nanoTime();
                for(Query q:queries)blackhole+=indexed(zip,index,q).size();long after=System.nanoTime();
                vanillaMs.add((middle-before)/1e6);indexedMs.add((after-middle)/1e6);
            }
            report.put("queries_per_round",queries.size());report.put("resource_results_with_repeated_queries",resources);
            report.put("listings_equivalent",true);report.put("stream_sha256_equivalent",streamChecks);
            report.put("vanilla_round_ms",vanillaMs);report.put("indexed_round_ms",indexedMs);
            report.put("vanilla_median_ms",median(vanillaMs));report.put("indexed_median_ms",median(indexedMs));
            report.put("limitation","Library benchmark, not measured startup/reload speedup in the actual modpack");
        }
        return report;
    }

    private static Set<String> vanillaNamespaces(ZipFile zip,PackType type,String packPrefix) {
        var result=new HashSet<String>();String prefix=(packPrefix.isEmpty()?"":packPrefix+"/")+type.getDirectory()+"/";
        for(var it=zip.entries();it.hasMoreElements();) {
            String name=it.nextElement().getName();
            if(!name.startsWith(prefix))continue;
            int slash=name.indexOf('/',prefix.length());if(slash<0)continue;
            String ns=name.substring(prefix.length(),slash);
            if(ns.equals(ns.toLowerCase(Locale.ROOT)))result.add(ns);
        }
        return result;
    }

    private static List<Found> vanilla(ZipFile zip,Query q) {
        String root=(q.packPrefix.isEmpty()?"":q.packPrefix+"/")+q.type.getDirectory()+"/"+q.namespace+"/";
        String prefix=root+q.prefix+"/";
        // Preserve even vanilla's empty-path double-slash behavior exactly.
        var found=new ArrayList<Found>();
        for(var it=zip.entries();it.hasMoreElements();) {
            ZipEntry entry=it.nextElement();String name=entry.getName();
            if(entry.isDirectory()||!name.startsWith(prefix))continue;
            ResourceLocation id=ResourceLocation.tryBuild(q.namespace,name.substring(root.length()));
            if(id!=null)found.add(new Found(id,IoSupplier.create(zip,entry)));
        }
        return found;
    }

    private static List<Found> indexed(ZipFile zip,ZipPackIndex index,Query q) {
        if(!q.packPrefix.isEmpty()||q.prefix.isEmpty())return vanilla(zip,q);
        var found=new ArrayList<Found>();index.listResources(q.type,q.namespace,q.prefix,zip,(id,stream)->found.add(new Found(id,stream)));return found;
    }

    private static List<String> activeRoots(ZipFile zip) throws Exception {
        var roots=new ArrayList<String>();roots.add("");ZipEntry metadata=zip.getEntry("pack.mcmeta");
        if(metadata==null)return roots;
        try(var reader=new InputStreamReader(zip.getInputStream(metadata),java.nio.charset.StandardCharsets.UTF_8)) {
            var pack=JsonParser.parseReader(reader).getAsJsonObject();if(!pack.has("overlays"))return roots;
            for(var e:pack.getAsJsonObject("overlays").getAsJsonArray("entries")) {
                var entry=e.getAsJsonObject();if(!entry.has("formats"))continue;
                var formats=entry.get("formats");int min,max;
                if(formats.isJsonPrimitive())min=max=formats.getAsInt();
                else {min=formats.getAsJsonArray().get(0).getAsInt();max=formats.getAsJsonArray().get(1).getAsInt();}
                if(min<=34&&max>=34)roots.add(entry.get("directory").getAsString());
            }
        }
        return roots;
    }

    private static String hash(IoSupplier<InputStream> supplier) throws Exception {
        var digest=MessageDigest.getInstance("SHA-256");int total=0;
        try(var stream=supplier.get()) {
            byte[] buffer=new byte[8192];for(int n;(n=stream.read(buffer))>=0;) {
                total+=n;if(total>16*1024*1024)throw new IOException("Stream exceeds private probe limit");digest.update(buffer,0,n);
            }
        }
        return HexFormat.of().formatHex(digest.digest());
    }
    private static double median(List<Double> values){var sorted=new ArrayList<>(values);Collections.sort(sorted);return sorted.get(sorted.size()/2);}
}
