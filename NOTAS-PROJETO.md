# Aetherfall Launcher: notas para continuar o projeto

## Arquitetura atual (em produção)
- `launcher-go/`: launcher de console em Go (é o que os jogadores usam).
  Build: `cd launcher-go && GOOS=windows GOARCH=amd64 go build -trimpath -ldflags="-s -w" -o AetherfallLauncher.exe .`
- O exe lê o manifest do Drive (ID `1zYRU62ygevDyMNeZR-XlcuXZOYc4S-_5`) e, se falhar, usa o `launcher-go/manifest.json` embutido.
- Mods: 185 baixam direto do Modrinth (campo `url`); os demais e todos os config/resourcepacks/shaderpacks
  são lidos por HTTP Range de dentro do zip público do Drive "Nova pasta.zip" (ID `1IPDEjzwf9MHGbNPb-COjmExVx7v8cm4_`),
  usando `zipOffset` {o = offset dos dados, c = tamanho comprimido, m = 0 store / 8 deflate}. Tudo é verificado por SHA-1.
- Estado por jogador: `<perfil>/.aetherfall_state.json`; config do exe: `%APPDATA%\AetherfallLauncher\config.json`.
- Mods que não estão no manifest são movidos para `<perfil>/mods_removidos_aetherfall`.
- Pasta pública no Drive: "Aetherfall Launcher" (ID `1dbdc_MUUrR34HlTmAf2kzadrATzMKepm`), com `AetherfallLauncher.zip` e `manifest.json`.

## Como publicar uma atualização do modpack (fluxo atual, via Drive)
1. Montar o zip com a raiz `Nova pasta/` contendo `mods/`, `config/`, `resourcepacks/`, `shaderpacks/`.
2. `python tools/resolve.py "<pasta mods>" mods.json` (consulta o Modrinth por hash).
3. `python tools/mkman.py <dir com pack/config etc> mods.json` → gera `manifest.json` base.
4. `python admin/gerar_manifest_drive.py "<zip>" manifest.json manifest-drive.json` (calcula offsets; ajuste ZIPID se o zip tiver novo ID).
5. No Drive, substituir o ZIP e o `manifest.json` por "Gerenciar versões → Enviar nova versão" (mantém os IDs/links).
   Atenção: o zip e o manifest precisam ser trocados juntos, porque os offsets dependem do zip.

## Alternativa preparada (ainda não ativa): GitHub
- Repositório: https://github.com/hirouartsdev-blip/Aetherfall
- `launcher/` (Python/tkinter) + `.github/workflows/build-launcher.yml` (gera o exe no Actions) + `admin/publicar.py`
  (publica mods via Releases + manifest no repo). Pode substituir o fluxo do Drive se for mais prático.

## Ideias pendentes
- Ícone e janela gráfica no launcher Go; adicionar o servidor automaticamente no servers.dat.
- Automatizar o passo 5 (upload no Drive) com a API do Drive.
