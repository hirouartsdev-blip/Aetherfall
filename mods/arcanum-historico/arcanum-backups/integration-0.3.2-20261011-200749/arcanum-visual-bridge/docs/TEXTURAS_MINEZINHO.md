# Pacotes de recursos do Minezinho

Aplicado em 10/10/2026. A tela de pacotes mostra esta lista de cima para baixo; os pacotes de cima têm prioridade. O arquivo `options.txt` armazena a lista na ordem inversa, conforme `PackSelectionModel` do Minecraft 1.21.1.

1. Enhanced Boss Bars
2. Ars Nouveau Refresh 1.2.0
3. Waystones 1.21.1
4. Drodi's Arsenal
5. Torches Reimagined
6. LowOnFire
7. Cubic Sun & Moon
8. Fresh Moves 3.1 com olhos animados
9. FA+ All Extensions
10. Fresh Animations 1.10.4
11. Mandala's GUI Darkmode
12. Recursos dos mods e recursos padrão, gerenciados pelo Minecraft/NeoForge.

Enhanced Boss Bars prevalece sobre as barras de chefe presentes no Mandala. FA+ All Extensions prevalece sobre o Fresh Animations base. Fresh Moves foi escolhido pelo jogador; FA+Player ficou desativado para evitar dois modelos de animação de personagem concorrentes. Os provedores de fonte do Enhanced Boss Bars e do FA+ All Extensions usam caracteres distintos e o Minecraft agrega os arquivos de fonte; não foi necessário modificar os pacotes.

Ars Loafers continua na pasta, desativado: seu `pack.mcmeta` declara formato 48, sem faixa de suporte para o formato 34 do Minecraft 1.21.1. Ars Nouveau Refresh declara explicitamente o formato 34. Os demais pacotes ativos declaram formato 34 ou uma faixa de compatibilidade que o inclui. Compatibilidade declarada não garante que cada recurso criado para versões posteriores tenha equivalente nesta versão.

Nenhum ZIP ou shader foi alterado. Só os campos `resourcePacks` e `incompatibleResourcePacks` de `options.txt` foram ajustados, com cópia do arquivo anterior em `Minezinho/arcanum-backups/resourcepacks-20261010-221109-057/options.txt`. Hashes e ordem completa: `RESOURCEPACK_INSTALLATION.json`. O script `scripts/Organize-ResourcePacks.ps1` permite reaplicar a seleção ou conferir o plano com `-PlanOnly`.
