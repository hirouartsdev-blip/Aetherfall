# Aetherfall Launcher: notas para continuar o projeto

## Arquitetura atual
- `launcher-go/`: launcher em Go (é o que os jogadores usam).
  - v2 (ainda não publicada): janela gráfica com WebView2 (`gui_windows.go` + página em `ui/`, embutida no exe e
    servida só em 127.0.0.1). Capa animada (`ui/capa.js`: frames gerados da `ui/capa.png`, dragão em pixel art que
    passa atrás das ilhas), botão "Atualizar e Jogar", barra de progresso, log e painel de novidades.
    Sem WebView2, ou com `-console`, cai no modo texto antigo (abre um console com `AllocConsole`).
  - Adiciona o servidor no topo do `servers.dat` do perfil (`servers.go`, leitor/escritor NBT que preserva tudo;
    guarda o original em `servers.dat.antes_do_aetherfall`; não mexe se o arquivo estiver ilegível).
  - `AETHERFALL_MANIFEST=<arquivo ou link>` faz o exe usar outro manifest (para testar antes de subir no Drive).
  - Distribuição: GitHub Actions (`.github/workflows/build-launcher.yml`) compila a cada push na `main` que mexe em
    `launcher-go/` e publica no Release "launcher": `AetherfallLauncher.zip` (link para os jogadores),
    `AetherfallLauncher.exe` e `launcher.json` ({version 2.0.<run>, url, sha256}).
    Link fixo: https://github.com/hirouartsdev-blip/Aetherfall/releases/download/launcher/AetherfallLauncher.zip
  - Autoatualização (`update.go`): ao abrir, o exe lê o `launcher.json`; se a versão for maior, baixa o exe, confere o
    SHA-256, renomeia o atual para `.old`, coloca o novo e reabre. Build local = versão "dev" (nunca se atualiza).
    Para testar: `AETHERFALL_UPDATE_JSON=<link de um launcher.json>`.
  - Minecraft Launcher oficial (`mcprofile.go`): se o perfil não é do CurseForge/Modrinth, instala o NeoForge
    (versão `serverNeoForge` = 21.1.268 em `mcprofile.go`, ou o campo opcional `neoforge` do manifest) com o Java do próprio Minecraft Launcher
    e cria a instalação "Aetherfall" no `launcher_profiles.json` (gameDir = pasta do perfil, 8 GB de memória ou 6 GB em PC com até 8 GB de RAM,
    selecionada). `AETHERFALL_MCDIR` troca a pasta .minecraft para testes.
  - Botão mostra "JOGAR" quando `lastVersion` (config) == versão do manifest; senão "ATUALIZAR E JOGAR".
  Build (Windows): `cd launcher-go && go build -trimpath -ldflags="-H windowsgui" -o AetherfallLauncher.exe .`
  (sem `-s -w` e sem PowerShell/cmd escondidos: isso fazia antivírus acusarem o exe; diálogos e abertura do jogo
  usam a API do Windows em `dialogs_windows.go`).
  Ícone/versão/manifest do exe: `launcher-go/rsrc_windows_amd64.syso` (já no repo; o `go build` usa sozinho).
  Os ícones `winres/icon-*.png` (16 a 256 px, pixel exato, sem suavização) saem de `tools/icone`:
  `cd tools/icone && go run main.go ../../launcher-go/winres`.
  Para refazer depois de mudar os ícones ou `winres/winres.json`:
  `go run github.com/tc-hib/go-winres@v0.3.3 make --arch amd64` dentro de `launcher-go/`.
  O exe declara DPI "per monitor v2": `windowSize()` multiplica o tamanho da janela pelo zoom da tela.
- O exe lê o manifest do Drive (ID `1zYRU62ygevDyMNeZR-XlcuXZOYc4S-_5`) e, se falhar, usa o `launcher-go/manifest.json` embutido.
- Mods: 185 baixam direto do Modrinth (campo `url`); os demais e todos os config/resourcepacks/shaderpacks
  são lidos por HTTP Range de dentro do zip público do Drive "Nova pasta.zip" (ID `1IPDEjzwf9MHGbNPb-COjmExVx7v8cm4_`),
  usando `zipOffset` {o = offset dos dados, c = tamanho comprimido, m = 0 store / 8 deflate}. Tudo é verificado por SHA-1.
- Estado por jogador: `<perfil>/.aetherfall_state.json`; config do exe: `%APPDATA%\AetherfallLauncher\config.json`.
- Mods que não estão no manifest: a pessoa marca quais manter (lembrados em `keepMods` no config); o resto vai para a Lixeira.
- Toda execução confere TUDO pelo SHA-1 (mods e config/resourcepacks/shaderpacks) e corrige qualquer diferença;
  configs mexidas pelo jogador voltam ao padrão do servidor.
- Pasta pública no Drive: "Aetherfall Launcher" (ID `1dbdc_MUUrR34HlTmAf2kzadrATzMKepm`), com `AetherfallLauncher.zip` e `manifest.json`.

## Como publicar uma atualização do modpack (fluxo atual, via Drive)
1. Montar o zip com a raiz `Nova pasta/` contendo `mods/`, `config/`, `resourcepacks/`, `shaderpacks/`.
2. `python tools/resolve.py "<pasta mods>" mods.json` (consulta o Modrinth por hash).
3. `python tools/mkman.py <dir com pack/config etc> mods.json` → gera `manifest.json` base.
4. `python admin/gerar_manifest_drive.py "<zip>" manifest.json manifest-drive.json` (calcula offsets; ajuste ZIPID se o zip tiver novo ID).
5. Escrever as novidades no topo de `admin/changelog.json` e rodar
   `python admin/aplicar_changelog.py manifest-drive.json admin/changelog.json` (campo opcional; o launcher antigo ignora).
   Para conferir na janela antes de subir: `$env:AETHERFALL_MANIFEST="manifest-drive.json"; .\AetherfallLauncher.exe`.
6. No Drive, substituir o ZIP e o `manifest.json` por "Gerenciar versões → Enviar nova versão" (mantém os IDs/links).
   Atenção: o zip e o manifest precisam ser trocados juntos, porque os offsets dependem do zip.

## Alternativa preparada (ainda não ativa): GitHub
- Repositório: https://github.com/hirouartsdev-blip/Aetherfall
- `launcher/` (Python/tkinter) + `.github/workflows/build-launcher.yml` (gera o exe no Actions) + `admin/publicar.py`
  (publica mods via Releases + manifest no repo). Pode substituir o fluxo do Drive se for mais prático.

## Ideias pendentes
- Publicar a v2 no Drive (AetherfallLauncher.zip) depois do OK do dono.
- Criar sozinho uma instalação "Aetherfall" no Minecraft Launcher oficial (NeoForge + launcher_profiles.json).
- Automatizar o passo 6 (upload no Drive) com a API do Drive.

## Configs do pack (desde 2026.12.06)
- O manifest do Drive tem `files` com link do GitHub (`pack/config/` no repo, URL presa a um commit):
  `DistantHorizons.toml` (100 chunks, `enableCloudRendering = false` para não duplicar as nuvens) e
  `overcast-client.toml` (nuvens do Cloud's Cloudy Clouds). O launcher força essas configs a cada abertura.
- Para mudar: troque o arquivo em `pack/config/`, faça commit/push, e no manifest atualize url (novo commit), sha1 e size.

## Configuração de vídeo do anfitrião (manifest 2026.12.07-2215)
- Campo opcional `hostVideo` no manifest: `{version, options (chaves do options.txt), files (config/, resourcepacks/, shaderpacks/)}`. Launcher antigo ignora.
- Launcher (`launcher-go/hostvideo.go`): caixinha aplica UMA vez (config `hostVideo`/`hostVideoApplied`); "Restaurar" zera `hostVideoApplied`. Backup em `options.txt.antes_do_anfitriao`.
- Dados em `pack/host/` (copiados da instância Minezinho; `pack/host/options.json` = opções escolhidas, sem fov/guiScale/fullscreen).
- Shaders "+ Aetherfall Nuvens" (padrão já com nuvens da shader desligadas) e Wisp vão para todos via `files`.
