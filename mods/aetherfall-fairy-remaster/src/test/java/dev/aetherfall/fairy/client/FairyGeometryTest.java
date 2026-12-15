package dev.aetherfall.fairy.client;

import com.iafenvoy.iceandfire.render.model.PixieModel;
import com.iafenvoy.uranus.client.model.AdvancedModelBox;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import java.lang.reflect.Field;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

/** Exercises real installed Uranus rendering and native jar/house poses in a JVM.
 * This is not a Mixin application test or an in-game test. */
class FairyGeometryTest {
    private static PixieModel assembled() throws ReflectiveOperationException {
        PixieModel model = new PixieModel();
        FairyGeometry.Parts p = FairyGeometry.create(model);
        Map<String, AdvancedModelBox> replacements = Map.ofEntries(
                Map.entry("Body", p.body()), Map.entry("Head", p.head()), Map.entry("Neck", p.neck()),
                Map.entry("Left_Arm", p.leftArm()), Map.entry("Right_Arm", p.rightArm()),
                Map.entry("Left_Leg", p.leftLeg()), Map.entry("Right_Leg", p.rightLeg()),
                Map.entry("Left_Wing", p.leftWing()), Map.entry("Left_Wing2", p.leftWing2()),
                Map.entry("Right_Wing", p.rightWing()), Map.entry("Right_Wing2", p.rightWing2()),
                Map.entry("Dress", p.dress()));
        for (Map.Entry<String, AdvancedModelBox> replacement : replacements.entrySet()) {
            Field field = PixieModel.class.getField(replacement.getKey());
            field.setAccessible(true);
            field.set(model, replacement.getValue());
        }
        FairyWingPose.apply(model);
        model.updateDefaultPose();
        return model;
    }

    @Test void actualUranusRendererScalesChildrenAndKeepsAtlasInBounds() throws Exception {
        PixieModel model = assembled();
        Capture capture = draw(model);
        assertTrue(capture.vertices.size() > 200);
        assertTrue(capture.positionsFinite);
        assertTrue(capture.uvInBounds);
        assertTrue(capture.normalsFinite);
        assertTrue(model.Body.scaleChildren);
        var export = Map.of("positions", capture.vertices, "uv", capture.uv, "normals", capture.normals,
                "scope", "Actual installed Uranus renderer output for the remastered neutral model, before entity .55 scale.");
        java.nio.file.Files.writeString(java.nio.file.Path.of("build", "actual-model-quads.json"),
                new com.google.gson.GsonBuilder().setPrettyPrinting().create().toJson(export));

        Capture head = new Capture();
        PoseStack pose = new PoseStack();
        model.Body.translateAndRotate(pose);
        model.Head.render(pose, head, 0, 0, -1);
        // The face keeps player proportions; sculpted hair may extend outside its cube.
        double headWidth = head.max(0) - head.min(0);
        assertTrue(headWidth >= 8.0 / 32 && headWidth < 12.0 / 32,
                "head/hair width escaped miniature proportions: " + headWidth);
    }

    @Test void nativeSittingJarAndHouseAreEquivalentAndResetWithoutAccumulation() throws Exception {
        PixieModel model = assembled();
        List<List<Float>> neutral = draw(model).vertices;
        model.animateInHouse(null);
        FairyWingPose.apply(model);
        List<List<Float>> inHouse = draw(model).vertices;
        assertNotEquals(neutral, inHouse);
        model.animateInHouse(null);
        FairyWingPose.apply(model);
        assertEquals(inHouse, draw(model).vertices);
        model.animateInJar(true, null, 0);
        FairyWingPose.apply(model);
        assertEquals(inHouse, draw(model).vertices);
        model.animateInJar(false, null, 0);
        FairyWingPose.apply(model);
        assertEquals(neutral, draw(model).vertices);
    }

    @Test void nativeWingWaveMovesCompleteWingsAndResetPreservesBodyScale() throws Exception {
        PixieModel model = assembled();
        List<List<Float>> neutral = draw(model).vertices;
        model.chainWave(new AdvancedModelBox[]{model.Left_Wing, model.Left_Wing2}, 1.1F, .75F, 1, 12, 1);
        model.chainWave(new AdvancedModelBox[]{model.Right_Wing, model.Right_Wing2}, 1.1F, .75F, 1, 12, 1);
        FairyWingPose.apply(model);
        assertNotEquals(neutral, draw(model).vertices);
        model.resetToDefaultPose();
        assertEquals(neutral, draw(model).vertices);
        assertEquals(.5F, model.Body.scaleX);
    }

    @Test void allNativeAnimatedJointsRemainReachableAndTiny() throws Exception {
        PixieModel model = assembled();
        int count = 0;
        for (AdvancedModelBox joint : model.getAllParts()) {
            if (joint != model.Body) assertSame(model.Body, joint.getParent());
            count++;
        }
        assertEquals(12, count);
        assertTrue(hairBoxes(model.Head) >= 3, "3D hair must contain multiple sculpted pieces");
        assertTrue(model.Neck.cubeList.isEmpty());
        for (AdvancedModelBox wing : List.of(model.Left_Wing, model.Left_Wing2, model.Right_Wing, model.Right_Wing2)) {
            wing.showModel = false;
        }
        Capture body = draw(model);
        double worldHeight = (body.max(1) - body.min(1)) * .55;
        assertTrue(worldHeight > .54 && worldHeight < .60, "neutral height was " + worldHeight);
    }

    @Test void legsHaveClearSeparationAndNoCoincidentFacesInNativePoses() throws Exception {
        PixieModel model = assembled();
        Map<String, Object> poseExport = new java.util.LinkedHashMap<>();
        poseExport.put("neutral", exported(draw(model)));
        Capture right = drawPart(model, model.Right_Leg);
        Capture left = drawPart(model, model.Left_Leg);
        assertTrue(left.min(0) - right.max(0) > 1e-5,
                "the two neutral legs touch or overlap, leaving coplanar inner faces");
        assertNoSharedVisibleQuad(right, left);
        model.animateInHouse(null);
        FairyWingPose.apply(model);
        assertNoSharedVisibleQuad(drawPart(model, model.Right_Leg), drawPart(model, model.Left_Leg));
        poseExport.put("nativeHouseSitting", exported(draw(model)));
        model.animateInJar(true, null, 0);
        FairyWingPose.apply(model);
        assertNoSharedVisibleQuad(drawPart(model, model.Right_Leg), drawPart(model, model.Left_Leg));
        for (float angle : new float[]{-.9F, .9F}) {
            model.resetToDefaultPose();
            model.Right_Leg.rotateAngleX = angle;
            model.Left_Leg.rotateAngleX = -angle;
            assertNoSharedVisibleQuad(drawPart(model, model.Right_Leg), drawPart(model, model.Left_Leg));
            Capture walk = draw(model);
            assertTrue(walk.positionsFinite && walk.normalsFinite && walk.uvInBounds);
            poseExport.put(angle < 0 ? "walkRightForward" : "walkLeftForward", exported(walk));
        }
        java.nio.file.Files.writeString(java.nio.file.Path.of("build", "actual-model-poses.json"),
                new com.google.gson.GsonBuilder().setPrettyPrinting().create().toJson(poseExport));
    }

    @Test void sculptedHairFollowsHeadRotationWithoutChangingOtherJoints() throws Exception {
        PixieModel model = assembled();
        assertTrue(hairBoxes(model.Head) >= 3);
        Capture before = drawPart(model, model.Head);
        List<List<Float>> bodyBefore = drawPart(model, model.Right_Arm).vertices;
        model.Head.rotateAngleY = .6F;
        model.Head.rotateAngleX = -.2F;
        Capture after = drawPart(model, model.Head);
        assertNotEquals(before.vertices, after.vertices);
        assertEquals(bodyBefore, drawPart(model, model.Right_Arm).vertices);
        assertEquals(before.vertices.size(), after.vertices.size());
        model.resetToDefaultPose();
        assertEquals(before.vertices, drawPart(model, model.Head).vertices);
    }

    @Test void sculptedHairKeepsTheEyesAndMouthGeometricallyOpen() throws Exception {
        PixieModel model = assembled();
        Capture hair = new Capture();
        for (var child : model.Head.childModels) {
            child.render(new PoseStack(), hair, 0, 0, -1);
        }
        // Rays are expressed in head-local units. They cover both eyes and the
        // central lower face; this does not assert anything about painted pixels.
        for (double x : new double[]{-2, 0, 2}) {
            for (double y : new double[]{-4.5, -3, -1.5}) {
                assertFalse(hairOccludesFaceRay(hair, x / 16, y / 16, -4.0 / 16),
                        "hair covers the central face at local x=" + x + ", y=" + y);
            }
        }
    }

    private static boolean hairOccludesFaceRay(Capture hair, double x, double y, double faceZ) {
        for (int i = 0; i < hair.vertices.size(); i += 4) {
            for (int[] indices : new int[][]{{0, 1, 2}, {0, 2, 3}}) {
                var a = hair.vertices.get(i + indices[0]);
                var b = hair.vertices.get(i + indices[1]);
                var c = hair.vertices.get(i + indices[2]);
                double denominator = (b.get(1) - c.get(1)) * (a.get(0) - c.get(0)) +
                        (c.get(0) - b.get(0)) * (a.get(1) - c.get(1));
                if (Math.abs(denominator) < 1e-12) continue;
                double wa = ((b.get(1) - c.get(1)) * (x - c.get(0)) +
                        (c.get(0) - b.get(0)) * (y - c.get(1))) / denominator;
                double wb = ((c.get(1) - a.get(1)) * (x - c.get(0)) +
                        (a.get(0) - c.get(0)) * (y - c.get(1))) / denominator;
                double wc = 1 - wa - wb;
                if (wa < -1e-7 || wb < -1e-7 || wc < -1e-7) continue;
                double z = wa * a.get(2) + wb * b.get(2) + wc * c.get(2);
                if (z < faceZ - 1e-6) return true;
            }
        }
        return false;
    }

    private static int hairBoxes(AdvancedModelBox head) {
        int boxes = 0;
        if (head.childModels == null) return 0;
        for (var child : head.childModels) {
            assertInstanceOf(AdvancedModelBox.class, child);
            AdvancedModelBox hair = (AdvancedModelBox) child;
            assertSame(head, hair.getParent());
            boxes += hair.cubeList.size() + hairBoxes(hair);
        }
        return boxes;
    }

    private static Capture drawPart(PixieModel model, AdvancedModelBox part) {
        Capture capture = new Capture();
        PoseStack pose = new PoseStack();
        model.Body.translateAndRotate(pose);
        part.render(pose, capture, 0, 0, -1);
        return capture;
    }

    private static Map<String, Object> exported(Capture capture) {
        return Map.of("positions", capture.vertices, "uv", capture.uv, "normals", capture.normals,
                "scope", "Installed Uranus geometry capture with native sitting or a posed walk, not a Minecraft world screenshot.");
    }

    private static void assertNoSharedVisibleQuad(Capture first, Capture second) {
        var faces = visibleQuads(first);
        for (String face : visibleQuads(second)) {
            assertFalse(faces.contains(face), "opposed leg surfaces occupy the same plane and rectangle");
        }
    }

    private static java.util.Set<String> visibleQuads(Capture capture) {
        var result = new java.util.HashSet<String>();
        for (int i = 0; i < capture.vertices.size(); i += 4) {
            var a = capture.vertices.get(i);
            var b = capture.vertices.get(i + 1);
            var c = capture.vertices.get(i + 2);
            var ab = new org.joml.Vector3f(b.get(0) - a.get(0), b.get(1) - a.get(1), b.get(2) - a.get(2));
            var ac = new org.joml.Vector3f(c.get(0) - a.get(0), c.get(1) - a.get(1), c.get(2) - a.get(2));
            if (ab.cross(ac).lengthSquared() < 1e-16) continue;
            var corners = new ArrayList<String>();
            for (int j = 0; j < 4; j++) {
                var vertex = capture.vertices.get(i + j);
                corners.add(Math.round(vertex.get(0) * 1_000_000) + "," +
                        Math.round(vertex.get(1) * 1_000_000) + "," +
                        Math.round(vertex.get(2) * 1_000_000));
            }
            java.util.Collections.sort(corners);
            result.add(String.join(";", corners));
        }
        return result;
    }

    @Test void faceUvRemappingPreservesVerticesNormalsAndAllowsBothAxisReversals() throws Exception {
        PixieModel model = assembled();
        var quad = model.Head.cubeList.getFirst().quads[4];
        var normal = new org.joml.Vector3f(quad.normal);
        var positions = java.util.Arrays.stream(quad.vertexPositions)
                .map(vertex -> new org.joml.Vector3f(vertex.position)).toList();
        FairyFaceUv.remap(quad, new FairyFaceUv.Rect(.8F, .9F, .2F, .3F));
        assertEquals(normal, quad.normal);
        for (int i = 0; i < 4; i++) {
            var vertex = quad.vertexPositions[i];
            assertEquals(positions.get(i), vertex.position);
            assertTrue(Math.abs(vertex.textureU - .8F) < 1e-6 || Math.abs(vertex.textureU - .2F) < 1e-6);
            assertTrue(Math.abs(vertex.textureV - .9F) < 1e-6 || Math.abs(vertex.textureV - .3F) < 1e-6);
        }
    }

    @Test void bothSidesOfEveryWingHaveTheSameCutoutOnAllFiveColors() throws Exception {
        PixieModel model = assembled();
        var report = new ArrayList<Map<String, Object>>();
        for (int color = 0; color < 5; color++) {
            var image = texture(color);
            int wingIndex = 0, paintedWings = 0;
            for (AdvancedModelBox wing : List.of(model.Left_Wing, model.Left_Wing2,
                    model.Right_Wing, model.Right_Wing2)) {
                if (wing.cubeList.isEmpty()) continue; // Native secondary animation joints remain available.
                paintedWings++;
                var box = wing.cubeList.getFirst();
                var front = box.quads[4];
                var back = box.quads[5];
                int comparisons = 0, mismatches = 0;
                for (int y = 0; y < 31; y++) {
                    for (int x = 0; x < 19; x++) {
                        float s = (x + .37F) / 19, t = (y + .41F) / 31;
                        var point = new org.joml.Vector3f();
                        float[] weights = {(1 - s) * (1 - t), s * (1 - t), s * t, (1 - s) * t};
                        for (int i = 0; i < 4; i++) point.fma(weights[i], front.vertexPositions[i].position);
                        var frontUv = uvAt(front, point);
                        var backUv = uvAt(back, point);
                        if (opaque(image, frontUv) != opaque(image, backUv)) mismatches++;
                        comparisons++;
                    }
                }
                report.add(Map.of("color", color, "wingIndex", wingIndex++,
                        "samples", comparisons, "mismatches", mismatches));
                assertTrue(mismatches <= 2, "wing front/back cutouts differ on color " + color +
                        ", wing " + (wingIndex - 1) + ": " + mismatches + " / " + comparisons);
            }
            assertEquals(2, paintedWings, "Expected two complete bilobed wings, with four visible lobes total");
        }
        java.nio.file.Files.writeString(java.nio.file.Path.of("build", "wing-alpha-review.json"),
                new com.google.gson.GsonBuilder().setPrettyPrinting().create().toJson(report));
    }

    @Test void completeWingArtworkHasTransparentMarginsInsteadOfSeveredEdges() throws Exception {
        PixieModel model = assembled();
        for (int color = 0; color < 5; color++) {
            var image = texture(color);
            for (AdvancedModelBox wing : List.of(model.Left_Wing, model.Right_Wing)) {
                var front = wing.cubeList.getFirst().quads[4];
                float uMin = 1, vMin = 1, uMax = 0, vMax = 0;
                for (var vertex : front.vertexPositions) {
                    uMin = Math.min(uMin, vertex.textureU); vMin = Math.min(vMin, vertex.textureV);
                    uMax = Math.max(uMax, vertex.textureU); vMax = Math.max(vMax, vertex.textureV);
                }
                int left = (int)Math.ceil(uMin * image.getWidth());
                int right = (int)Math.floor(uMax * image.getWidth()) - 1;
                int top = (int)Math.ceil(vMin * image.getHeight());
                int bottom = (int)Math.floor(vMax * image.getHeight()) - 1;
                int visibleBorder = 0;
                for (int x = left; x <= right; x++) {
                    if ((image.getRGB(x, top) >>> 24) > 25) visibleBorder++;
                    if ((image.getRGB(x, bottom) >>> 24) > 25) visibleBorder++;
                }
                for (int y = top; y <= bottom; y++) {
                    if ((image.getRGB(left, y) >>> 24) > 25) visibleBorder++;
                    if ((image.getRGB(right, y) >>> 24) > 25) visibleBorder++;
                }
                assertEquals(0, visibleBorder, "wing UV boundary cuts through visible artwork on color " + color);
            }
        }
    }

    @Test void nativeFlapExtremesFoldBehindTheBackWithoutCoveringFaceOrTorso() throws Exception {
        PixieModel model = assembled();
        var image = texture(0);
        for (float phase : new float[]{-.75F, 0, .75F}) {
            model.resetToDefaultPose();
            model.Right_Wing.rotateAngleX = phase;
            model.Left_Wing.rotateAngleX = phase;
            FairyWingPose.apply(model);
            assertEquals(0, model.Right_Wing.rotateAngleX, 1e-6);
            assertEquals(0, model.Left_Wing.rotateAngleX, 1e-6);
            assertTrue(model.Right_Wing.rotateAngleY >= .1F - 1e-6 && model.Right_Wing.rotateAngleY <= .7F + 1e-6);
            assertTrue(model.Left_Wing.rotateAngleY <= -.1F + 1e-6 && model.Left_Wing.rotateAngleY >= -.7F - 1e-6);
            assertWingFaceWindowOpen(model, image);
        }
        model.animateInHouse(null);
        FairyWingPose.apply(model);
        assertWingFaceWindowOpen(model, image);
    }

    private static void assertWingFaceWindowOpen(PixieModel model, java.awt.image.BufferedImage image) {
        var pose = new PoseStack();
        model.Body.translateAndRotate(pose);
        var torsoPose = new org.joml.Matrix4f(pose.last().pose());
        model.Head.translateAndRotate(pose);
        for (var wing : List.of(model.Left_Wing, model.Right_Wing)) {
            Capture capture = drawPart(model, wing);
            for (float x : new float[]{-2, 0, 2}) for (float y : new float[]{-4.5F, -3, -1.5F}) {
                var facePoint = pose.last().pose().transformPosition(new org.joml.Vector3f(x / 16, y / 16, -4F / 16));
                assertFalse(wingOccludesFaceRay(capture, image, facePoint),
                        "A visible wing crosses the eye/mouth window at x=" + x + ", y=" + y);
            }
            for (float x : new float[]{-2, 0, 2}) for (float y : new float[]{-8, -3}) {
                var chestPoint = torsoPose.transformPosition(new org.joml.Vector3f(x / 16, y / 16, -2F / 16));
                assertFalse(wingOccludesFaceRay(capture, image, chestPoint),
                        "A visible wing crosses the central front of the coat at x=" + x + ", y=" + y);
            }
        }
    }

    private static boolean wingOccludesFaceRay(Capture capture, java.awt.image.BufferedImage image,
                                               org.joml.Vector3f point) {
        for (int i = 0; i < capture.vertices.size(); i += 4) for (int[] tri : new int[][]{{0,1,2},{0,2,3}}) {
            var a = capture.vertices.get(i + tri[0]); var b = capture.vertices.get(i + tri[1]); var c = capture.vertices.get(i + tri[2]);
            double den = (b.get(1) - c.get(1)) * (a.get(0) - c.get(0)) +
                    (c.get(0) - b.get(0)) * (a.get(1) - c.get(1));
            if (Math.abs(den) < 1e-12) continue;
            double wa = ((b.get(1) - c.get(1)) * (point.x - c.get(0)) + (c.get(0) - b.get(0)) * (point.y - c.get(1))) / den;
            double wb = ((c.get(1) - a.get(1)) * (point.x - c.get(0)) + (a.get(0) - c.get(0)) * (point.y - c.get(1))) / den;
            double wc = 1 - wa - wb;
            if (wa < -1e-7 || wb < -1e-7 || wc < -1e-7) continue;
            double z = wa * a.get(2) + wb * b.get(2) + wc * c.get(2);
            if (z >= point.z - 1e-6) continue;
            var ua = capture.uv.get(i + tri[0]); var ub = capture.uv.get(i + tri[1]); var uc = capture.uv.get(i + tri[2]);
            var uv = new org.joml.Vector2f((float)(wa * ua.get(0) + wb * ub.get(0) + wc * uc.get(0)),
                    (float)(wa * ua.get(1) + wb * ub.get(1) + wc * uc.get(1)));
            if (opaque(image, uv)) return true;
        }
        return false;
    }

    @Test void rearGarmentUsesPlainClothAndBeltInsteadOfTheFrontCollarAndClasp() throws Exception {
        com.google.gson.JsonObject registration;
        try (var stream = FairyGeometryTest.class.getResourceAsStream(
                "/assets/aetherfall_fairy_remaster/models/pixie_face_uv.json")) {
            assertNotNull(stream);
            registration = com.google.gson.JsonParser.parseReader(new java.io.InputStreamReader(stream,
                    java.nio.charset.StandardCharsets.UTF_8)).getAsJsonObject();
        }
        var parts = registration.getAsJsonObject("parts");
        var backCloth = parts.getAsJsonObject("backPanel").getAsJsonArray("south");
        var backBelt = parts.getAsJsonObject("backBelt").getAsJsonArray("south");
        int[] clothPixels = patchPixels(texture(0), registration, backCloth);
        assertTrue(clothPixels.length > 100, "Back cloth must have its own usable patch");
        long ivory = java.util.Arrays.stream(clothPixels).filter(color -> {
            int r = color >> 16 & 255, g = color >> 8 & 255, b = color & 255;
            return Math.min(r, Math.min(g, b)) > 170 && Math.max(r, Math.max(g, b)) - Math.min(r, Math.min(g, b)) < 90;
        }).count();
        assertEquals(0, ivory, "The rose fairy's upper back still contains the front ivory collar");
        for (int i = 0; i < 5; i++) {
            int[] beltPixels = patchPixels(texture(i), registration, backBelt);
            assertTrue(beltPixels.length > 30);
            long gold = java.util.Arrays.stream(beltPixels).filter(color -> {
                int r = color >> 16 & 255, g = color >> 8 & 255, b = color & 255;
                return r > 150 && g > 110 && b < 140 && r > b + 50;
            }).count();
            assertEquals(0, gold, "The rear belt still contains a front gold clasp on color " + i);
        }
        // Hiding the old body-back face is necessary; otherwise its duplicated
        // collar can still show behind the new panels at seams or grazing angles.
        PixieModel model = assembled();
        var oldBack = model.Body.cubeList.getFirst().quads[5];
        for (var vertex : oldBack.vertexPositions) {
            assertFalse(opaque(texture(0), new org.joml.Vector2f(vertex.textureU, vertex.textureV)),
                    "The original copied body-back texture is still visible");
        }
    }

    private static int[] patchPixels(java.awt.image.BufferedImage image, com.google.gson.JsonObject registration,
                                     com.google.gson.JsonArray rectangle) {
        var sourceSize = registration.getAsJsonArray("sourceSize");
        double sx = image.getWidth() / sourceSize.get(0).getAsDouble();
        double sy = image.getHeight() / sourceSize.get(1).getAsDouble();
        int left = (int)Math.ceil(Math.min(rectangle.get(0).getAsDouble(), rectangle.get(2).getAsDouble()) * sx);
        int right = (int)Math.floor(Math.max(rectangle.get(0).getAsDouble(), rectangle.get(2).getAsDouble()) * sx);
        int top = (int)Math.ceil(Math.min(rectangle.get(1).getAsDouble(), rectangle.get(3).getAsDouble()) * sy);
        int bottom = (int)Math.floor(Math.max(rectangle.get(1).getAsDouble(), rectangle.get(3).getAsDouble()) * sy);
        var pixels = new java.util.ArrayList<Integer>();
        for (int y = top; y < bottom; y++) for (int x = left; x < right; x++) {
            int color = image.getRGB(x, y);
            if ((color >>> 24) > 25) pixels.add(color);
        }
        return pixels.stream().mapToInt(Integer::intValue).toArray();
    }

    /** Locate texture UV at the same physical point, independent of face winding. */
    private static org.joml.Vector2f uvAt(com.iafenvoy.uranus.client.model.TabulaModelRenderUtils.TexturedQuad quad,
                                         org.joml.Vector3f point) {
        for (int[] tri : new int[][]{{0, 1, 2}, {0, 2, 3}}) {
            var a = quad.vertexPositions[tri[0]];
            var b = quad.vertexPositions[tri[1]];
            var c = quad.vertexPositions[tri[2]];
            var ab = new org.joml.Vector3f(b.position).sub(a.position);
            var ac = new org.joml.Vector3f(c.position).sub(a.position);
            var ap = new org.joml.Vector3f(point).sub(a.position);
            double d00 = ab.dot(ab), d01 = ab.dot(ac), d11 = ac.dot(ac);
            double d20 = ap.dot(ab), d21 = ap.dot(ac);
            double denominator = d00 * d11 - d01 * d01;
            if (Math.abs(denominator) < 1e-12) continue;
            double wb = (d11 * d20 - d01 * d21) / denominator;
            double wc = (d00 * d21 - d01 * d20) / denominator;
            double wa = 1 - wb - wc;
            if (wa < -1e-5 || wb < -1e-5 || wc < -1e-5) continue;
            return new org.joml.Vector2f((float)(wa * a.textureU + wb * b.textureU + wc * c.textureU),
                    (float)(wa * a.textureV + wb * b.textureV + wc * c.textureV));
        }
        throw new AssertionError("Wing opposite faces do not occupy the same plane/rectangle");
    }

    private static java.awt.image.BufferedImage texture(int color) throws java.io.IOException {
        try (var stream = FairyGeometryTest.class.getResourceAsStream(
                "/assets/iceandfire/textures/entity/pixie/pixie_" + color + ".png")) {
            assertNotNull(stream, "Missing fairy texture " + color);
            var result = javax.imageio.ImageIO.read(stream);
            assertNotNull(result, "Unreadable fairy texture " + color);
            return result;
        }
    }

    private static boolean opaque(java.awt.image.BufferedImage image, org.joml.Vector2f uv) {
        int x = Math.max(0, Math.min(image.getWidth() - 1, (int)Math.floor(uv.x * image.getWidth())));
        int y = Math.max(0, Math.min(image.getHeight() - 1, (int)Math.floor(uv.y * image.getHeight())));
        return (image.getRGB(x, y) >>> 24) > 25;
    }

    private static Capture draw(PixieModel model) {
        Capture c = new Capture();
        model.renderToBuffer(new PoseStack(), c, 0, 0, -1);
        return c;
    }

    private static final class Capture implements VertexConsumer {
        final List<List<Float>> vertices = new ArrayList<>();
        final List<List<Float>> uv = new ArrayList<>();
        final List<List<Float>> normals = new ArrayList<>();
        boolean positionsFinite = true, normalsFinite = true, uvInBounds = true;
        @Override public VertexConsumer addVertex(float x, float y, float z) {
            positionsFinite &= Float.isFinite(x) && Float.isFinite(y) && Float.isFinite(z);
            vertices.add(List.of(x, y, z));
            return this;
        }
        @Override public VertexConsumer setColor(int r, int g, int b, int a) { return this; }
        @Override public VertexConsumer setUv(float u, float v) {
            uvInBounds &= Float.isFinite(u) && Float.isFinite(v) && u >= 0 && u <= 1 && v >= 0 && v <= 1;
            uv.add(List.of(u, v));
            return this;
        }
        @Override public VertexConsumer setUv1(int u, int v) { return this; }
        @Override public VertexConsumer setUv2(int u, int v) { return this; }
        @Override public VertexConsumer setNormal(float x, float y, float z) {
            normalsFinite &= Float.isFinite(x) && Float.isFinite(y) && Float.isFinite(z);
            normals.add(List.of(x, y, z));
            return this;
        }
        double max(int axis) { return vertices.stream().mapToDouble(v -> v.get(axis)).max().orElseThrow(); }
        double min(int axis) { return vertices.stream().mapToDouble(v -> v.get(axis)).min().orElseThrow(); }
    }
}
