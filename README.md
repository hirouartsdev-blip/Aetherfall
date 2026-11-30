# Aetherfall: modpack do servidor

Servidor: `enx-cirion-76.enx.host:10097` (Minecraft 1.21.1 + NeoForge)

## Para jogadores
1. Crie no CurseForge um perfil **1.21.1 + NeoForge** (ou use o launcher oficial com NeoForge instalado).
2. Baixe o **AetherfallLauncher.exe** em [Releases → launcher](../../releases/tag/launcher).
3. Abra, escolha a pasta do perfil uma vez e clique em **ATUALIZAR E JOGAR**.
   Sempre que o servidor mudar os mods, é só abrir de novo: ele baixa só o que mudou.

> O Windows pode mostrar "O Windows protegeu o computador": clique em **Mais informações → Executar assim mesmo** (o programa não é assinado).

Mods que saem do pack vão para `mods_removidos_aetherfall` dentro do perfil, nada é apagado de vez.

## Para o dono do servidor: publicar uma atualização
Mexa nos mods/configs do **seu** perfil normalmente e depois rode:

```
python admin/publicar.py "C:\caminho\da\pasta\do\perfil"
```

Ele copia as configs, usa o link do Modrinth para os mods que estão lá, envia o resto para o
Release `mods` daqui, gera o `manifest.json` e dá push. Precisa de `git` e do `gh` logado
(ou da variável `GITHUB_TOKEN`).

## Como funciona
- `manifest.json`: lista de mods (nome, SHA-1, tamanho, link) e dos arquivos de config.
- `pack/`: config, resourcepacks e shaderpacks.
- `launcher/`: código do .exe; o GitHub Actions gera o .exe sozinho a cada mudança.
