"""Validate and package the built add-on without copying third-party JARs or worlds."""
from datetime import datetime, timezone, timedelta
import hashlib
import json
from pathlib import Path
import shutil
import tomllib
import zipfile

ROOT = Path(__file__).resolve().parents[1]
DELIVERY = ROOT / "delivery"
NAME = "aetherfall-pack-fixes-1.21.1-0.1.0.jar"


def sha(path): return hashlib.sha256(path.read_bytes()).hexdigest()
def load(path): return json.loads(path.read_text(encoding="utf-8"))


def main():
    DELIVERY.mkdir(exist_ok=True)
    positive = load(ROOT / "audit/validation-positive.json")
    negative = load(ROOT / "audit/validation-fallback.json")
    assert positive["status"] == negative["status"] == "PASS"
    assert positive["actual_placement_cases"] == 4096
    assert negative["unknown_bytecode_native_fallback"] == "PASS"
    build = (ROOT / "audit/build-final.log").read_text(encoding="utf-8-sig")
    assert "BUILD SUCCESSFUL" in build and "CSA_CACHE_ACCEPTANCE PASS assertions=512022" in build
    repairs = load(ROOT / "audit/resource-repairs.json")
    source = ROOT / "build/libs" / NAME
    with zipfile.ZipFile(source) as z:
        assert z.testzip() is None
        names = z.namelist()
        assert not any("smoke" in name.lower() for name in names)
        metadata = tomllib.loads(z.read("META-INF/neoforge.mods.toml").decode("utf-8"))
        assert metadata["mods"][0]["modId"] == "aetherfall_pack_fixes"
        assert metadata["mods"][0]["version"] == "1.21.1-0.1.0"
        assert len(json.loads(z.read("aetherfall_pack_fixes.contracts.json"))) == 4
        for row in repairs:
            assert hashlib.sha256(z.read(row["resource"])).hexdigest() == row["patched_sha256"]
    shutil.copy2(source, DELIVERY / NAME)
    shutil.copy2(ROOT / "build/libs" / NAME.replace(".jar", "-sources.jar"), DELIVERY)
    baseline = load(ROOT / "audit/inventory/baseline.json")
    installed = False
    backup = "Ainda nao instalado; Minecraft deve estar fechado para instalar."
    if (DELIVERY / "installation.json").is_file():
        receipt = load(DELIVERY / "installation.json")
        target = Path(receipt["profile"]) / receipt["added_jar"]
        installed = target.is_file() and sha(target) == sha(source)
        if installed: backup = receipt["backup"]
    validation = {"status": "PASS", "jar": NAME, "jar_sha256": sha(source),
                  "created_brt": datetime.now(timezone(timedelta(hours=-3))).isoformat(),
                  "top_level_mod_jars_audited": len(baseline["top_level_jars"]),
                  "metadata_entries_including_embedded": len(baseline["mods_including_nested"]),
                  "pure_cache_assertions": 512022, "native_placement_cases": 4096,
                  "recovered_animations": positive["restored_animation_count"],
                  "repaired_animation_channels": 126, "preserved_animation_channels": 501,
                  "validated_map_icons": positive["map_icons_validated"],
                  "native_recipe_decode": "PASS", "unknown_code_native_fallback": "PASS",
                  "patched_resource_files": len(repairs), "third_party_jars_bundled": False,
                  "production_worlds_used_for_tests": False, "client_visual_test": "NOT_RUN",
                  "fps_benchmark": "NOT_RUN", "installed": installed}
    (DELIVERY / "validation.json").write_text(json.dumps(validation, ensure_ascii=False, indent=2) + "\n", encoding="utf-8")
    report = f"""AETHERFALL PACK FIXES 0.1.0 - AUDITORIA E ENTREGA

Estado: {'INSTALADO; carrega no proximo inicio completo do Minecraft.' if installed else 'CRIADO, COMPILADO E VALIDADO; instalacao ainda pendente.'}
Minecraft 1.21.1 / NeoForge 21.1.259 / Java 21.
Perfil: {baseline['profile']}
JAR: {NAME}
SHA-256: {sha(source)}
Backup/estado da instalacao: {backup}

ESCOPO EXAMINADO
Inventario de 242 JARs principais e 333 entradas de metadados, incluindo
bibliotecas embutidas. Sete arquivos de log/crash recentes foram classificados,
incluindo debug.log de 51 MB. A analise aprofundada de codigo/recursos focou
os componentes com falhas comprovadas nos registros; isso nao significa
auditoria linha a linha de todo o codigo dos 242 mods.

OTIMIZACAO REAL DE GERACAO - CREATE STRUCTURES ARISE
O snapshot de debug.log continha 247.776 leituras de configuracao CSA,
ocupando aproximadamente 40,1 MB de 51,1 MB (78,5% dos bytes).
As chamadas vieram principalmente dos trabalhadores de geracao do DH e
da geracao normal. A mesma configuracao de spacing/separation era resolvida
repetidamente, com criacao de caminhos, objetos intermediarios e mensagens.
O cache guarda dois inteiros por objeto de posicionamento e reutiliza esses
resultados enquanto a configuracao nao muda. ConfigValue.set, clearCache,
recarga e descarregamento invalidam o cache por identidade do SPEC do CSA.
Nao ha cache de RNG, sementes ou coordenadas. Nenhum novo trabalhador e
criado e nenhuma regra de densidade/espacamento de estruturas foi reduzida.
Os tres hooks so ativam juntos se os quatro contratos de bytecode auditados
coincidirem. Codigo desconhecido mantem o comportamento original.

CORRECOES DE RECURSOS
1. Choup's Drakvyrn: 126 canais invalidos com vetores 'linear' recuperados
   da animacao irma nativa do proprio mod. Os outros 501 canais permanecem
   identicos. Tres arquivos sao sobrepostos; 14 animacoes antes rejeitadas
   passam no baker real GeckoLib 4.9.3. Variacoes validas foram preservadas.
2. Antique Atlas: alias 'savana' para a definicao nativa 'savanna'. O codigo
   buscava o nome sem o segundo N; o arquivo nao existia, impedindo o registro
   desse tipo de terreno e permitindo novas tentativas de autorregistro.
   Isso nao corrige automaticamente todos os biomas de mods sem definicao.
3. Integrated Dungeons Arise: 14 mapIcon BANNER_* passam a banner_*.
   Todos existem no registro nativo. Trocas, custos, estruturas e raridades
   permanecem identicos; nenhum mapa foi removido.
4. Vital Delight: ingrediente minecraft:razor_leaf corrigido para
   vital_herbs:razor_leaf, confirmado na receita nativa de Vital Herbs.
   Resultado, ingredientes restantes, custo e tempo foram preservados.

VALIDACAO CONCLUIDA
- Build Java 21/NeoForge aprovado; arquivo JAR integro e sem codigo de teste.
- 512.022 verificacoes de cache, concorrencia e recarga.
- Inicializacao NeoForge real e isolada com os JARs originais envolvidos.
- 4.096 posicoes geradas pelas classes reais CSA identicas com/sem cache,
  incluindo spreads LINEAR/TRIANGULAR e mudancas do multiplicador global.
- set() e afterReload() reais invalidaram os resultados corretamente.
- Baker GeckoLib real: 14 animacoes recuperadas, sem perder nomes do arquivo.
- 14 icones validados no registro; receita decodificada pelo codec nativo.
- Uma alteracao inofensiva simulada no bytecode desativou o grupo inteiro;
  a inicializacao e os demais reparos continuaram funcionando.
- Microteste: 1.000.000 candidatos, 2.000.000 calculos nativos sem cache
  versus 2 no cache quente. Isto mede consultas evitadas, NAO ganho de FPS.
- Os testes nao abriram mundos de producao nem a interface do cliente.

LIMITES E OUTROS ACHADOS
O beneficio esperado e principalmente menos trabalho de CPU/IO ao gerar
terreno e LODs; FPS e aparencia final ainda precisam de verificacao em jogo.
BSL em uma RX 560 continua sujeito ao limite da GPU; este mod nao promete
FPS minimo nem elimina o custo de shaders, entidades ou geracao pesada.

Essential: o crash 17:28:51 foi causado por JAR ausente durante aquela sessao.
O URL inicial era correto e o artefato reapareceu as 17:29:11; sessoes posteriores
carregaram o Essential. Nao foi inventado um patch de conversao de caminhos.
Sable: 35 pacotes de subnivel ausente em cerca de 49 minutos, agrupados em
eventos de ragdoll, nao uma tempestade por quadro. Movimento/fisica nao foram
alterados sem uma reproducao que prove um conserto seguro.
Veil/IrisVeil: avisos correlacionados a recargas de shaders continuam como
pendencia de compatibilidade; nao foram escondidos por um filtro de log.
Outras receitas/tags e avisos opcionais permanecem registrados no inventario
de logs. Nao houve remocao indiscriminada de mods, bibliotecas ou conteudo.
O fechamento mais recente observado levou cerca de dois segundos; nao ha
evidencia suficiente para modificar o salvamento de chunks ou abandonar filas.

PRESERVACAO E COMPATIBILIDADE
A instalacao acrescenta somente o JAR novo e cria um recibo/backup.
Nao altera options.txt, selecao/ordem de texturas, Iris/BSL, DH, memoria,
mods existentes, mundos, SQLite do DH, inventarios, Lootr, mana ou feiticos.
O complemento nao registra itens/entidades/blocos nem payloads de rede novos.
As dependencias de recursos ficam vinculadas as versoes auditadas para
evitar aplicar silenciosamente animacoes/receitas antigas a um mod atualizado.
Drakvyrn tem nome de arquivo v3.0.4, mas declara versao interna 3.0.3.

FONTES E ARQUIVOS DE EVIDENCIA
audit/inventory/baseline.json - versoes e hashes originais.
audit/logs/summary.json - contagens, repeticoes e exemplos por log.
audit/resource-repairs.json - cada caminho alterado e seus hashes.
audit/validation-positive.json - equivalencia/recarga e recursos reais.
audit/validation-fallback.json - recusa segura de bytecode nao auditado.
audit/build-final.log - compilacao e verificacoes de cache.
src/main/resources/THIRD-PARTY-NOTICES.txt - origem dos recursos nativos.
Referencia de metadados/mixins NeoForge 1.21.1:
https://github.com/NeoForgeMDKs/MDK-1.21.1-ModDevGradle/blob/main/src/main/templates/META-INF/neoforge.mods.toml
"""
    (DELIVERY / "RELATORIO.txt").write_text(report, encoding="utf-8")
    instructions = f"""AETHERFALL PACK FIXES 0.1.0

{'Instalado no perfil informado.' if installed else 'Preparado para instalacao; feche o Minecraft antes de acrescentar o complemento.'}

Para instalar manualmente: copie SOMENTE {NAME} para a pasta mods do
Aetherfall 2.0 com Minecraft fechado. Reabra o jogo normalmente.
O ZIP de fontes e os arquivos -sources.jar nao devem ir para mods.

Para remover: feche o jogo e remova somente o JAR deste complemento.
O script Reverter.ps1 no backup da instalacao tambem faz isso com verificacao
do hash. A instalacao nao troca os arquivos de configuracao do seu perfil.

Leia RELATORIO.txt para o que foi corrigido, testes e limites da validacao.
"""
    (DELIVERY / "COMO-USAR.txt").write_text(instructions, encoding="utf-8")
    source_zip = DELIVERY / "Aetherfall-Pack-Fixes-0.1.0-fontes.zip"
    source_files = []
    for dirname in ("src", "gradle", "scripts"):
        source_files.extend(p for p in (ROOT / dirname).rglob("*") if p.is_file() and "__pycache__" not in p.parts)
    source_files += [ROOT / name for name in ("build.gradle", "settings.gradle", "gradle.properties", "gradlew.bat")]
    with zipfile.ZipFile(source_zip, "w", zipfile.ZIP_DEFLATED) as z:
        for path in source_files: z.write(path, path.relative_to(ROOT).as_posix())
    hashes = {name: sha(DELIVERY / name) for name in (NAME, NAME.replace(".jar", "-sources.jar"), source_zip.name, "RELATORIO.txt", "COMO-USAR.txt", "validation.json")}
    (DELIVERY / "SHA256SUMS.json").write_text(json.dumps(hashes, ensure_ascii=False, indent=2) + "\n", encoding="utf-8")
    bundle = DELIVERY / "Aetherfall-Pack-Fixes-0.1.0.zip"
    with zipfile.ZipFile(bundle, "w", zipfile.ZIP_DEFLATED) as z:
        for name in (*hashes.keys(), "SHA256SUMS.json"): z.write(DELIVERY / name, name)
    print(json.dumps({"jar": NAME, "sha256": sha(source), "bundle": str(bundle), "installed": installed, "validation": "PASS"}, ensure_ascii=False))


if __name__ == "__main__": main()
