# Arcano — roupas elementais

Entrega 0.4.13-concept-robes, revisão visual baseada nas fontes locais da integração 0.4.9 e nos acessórios da 0.4.11.
Minecraft 1.21.1, NeoForge 21.1.257, Java 21 e Iron's Spellbooks 3.16.3.

Esta rodada modifica Natureza, Gelo e Vento: três conjuntos de quatro peças
(chapéu, veste, calças e botas), totalizando 12 peças com novos recursos visuais.
O mod conserva os 56 IDs elementais das 14 escolas e as quatro peças de estudante.
Natureza, Gelo e Vento recebem modelos e texturas próprios derivados do conceito
aprovado pelo usuário em `inspection/elemental-concepts-v6/nature-ice-wind-concept.png`.
Os outros onze conjuntos e as peças de estudante conservam sua implementação anterior.
As peças usam as proporções comuns do jogador, para uso feminino ou masculino.
O conceito orienta as proporções, a paleta e os detalhes; a implementação usa
malhas voxel próprias e mapas UV adequados ao equipamento do jogador.
Os três conjuntos novos usam atlas coloridos de 128 × 128 pixels, acompanhados de
versões em cinza para tingimento independente de tecido, acabamento e acessórios.
No padrão, a paleta pintada é preservada; ao escolher outra cor, somente o canal
correspondente muda. Partes fixas, como couro e ornamentos definidos na malha,
conservam sua aparência original.

| Elemento | Identidade do modelo |
| --- | --- |
| Arcano | Tecidos violetas, acabamento dourado, cristais e pergaminhos |
| Terra | Tecidos marrons, ornamentos verdes, musgo e bolsa de couro |
| Fogo | Tecidos vinho, acabamento quente, fungos do Nether e netherrack |
| Gravidade | Tecidos roxos, ornamentação de astrólogo, lua e estrelas |
| Sagrado | Tecidos claros, acabamento dourado e ornamentação sagrada |
| Gelo | Tecidos azul-claro, cristais e acabamento gelado |
| Relâmpago | Contraste azul e dourado com ornamentação de raio |
| Natureza | Tecidos verdes, folhas, flores e bolsa de ervas |
| Necromancia | Tecidos escuros, caveira, corrente de ossos e bolsa de couro |
| Invocação | Tecidos verdes azulados, cinto de invocador e pergaminhos |
| Tempo | Tecidos ocres, mostradores de relógio e ampulheta |
| Vazio | Tecidos escuros e violetas com amuleto de eclipse |
| Água | Tecidos azuis, ornamentos marinhos, concha e garrafa |
| Vento | Tecidos claros, penas e acabamento azul-claro |

As cores de equipamento são independentes das cores dos nós da árvore;
esta revisão não altera habilidades, receitas ou bônus.

## Prévia

- `inspection/elemental-robes-v6/elemental-robes-contact-sheet.png`: modelos vestidos.
- `inspection/elemental-robes-v6/elemental-model-item-icons.png`: os 56 ícones derivados dos modelos.
- Vistas frontal e em perspectiva individuais estão no mesmo diretório.

As imagens são renderizações dos cubos, UVs, texturas e cores dos arquivos
incluídos, e não ilustrações de conceito. A prévia externa não confirma a
apresentação de iluminação, animação ou shaders no cliente Minecraft.

## Bônus por peça

Mantêm-se armadura, resistência, durabilidade e atributos nativos de WizardArmorItem,
incluindo 125 de mana e 5% de poder geral por peça. O bônus elemental é adicional:

| Roupa | Bônus adicional |
| --- | --- |
| Arcano | 2% de poder geral |
| Terra e Natureza | 3% de poder de Natureza |
| Fogo | 3% de poder de Fogo |
| Gravidade | 3% de poder Ender |
| Sagrado | 3% de poder Sagrado |
| Gelo | 3% de poder de Gelo |
| Relâmpago | 3% de poder de Relâmpago |
| Necromancia | 3% de poder de Sangue |
| Invocação | 3% de poder de Evocação |
| Tempo | 2% de redução de recarga |
| Vazio | 3% de poder Eldritch |
| Água | 3% de regeneração de mana |
| Vento | 3% de poder de Vento; Evocação quando Wind Spellbooks estiver ausente |

São os atributos realmente consumidos pelos mods de magia presentes. As 14
identidades Arcano não representam 14 escolas nativas distintas do Iron's.
Redução de recarga obedece à fórmula e ao limite suave do Iron's. Os atributos
da árvore, a reserva de mana e os custos por grimório continuam no fluxo existente.

## Como obter

As peças aparecem na aba Arcanum. Na sobrevivência, coloque a peça Wizard original
sozinha na bancada para convertê-la em uma peça de estudante, então combine a peça
de estudante com um catalisador. Qualquer posição na bancada funciona.

| Elemento | Catalisador |
| --- | --- |
| Arcano | Fragmento de ametista |
| Terra | Bola de argila |
| Fogo | Pó de blaze |
| Gravidade | Obsidiana |
| Sagrado | Pó de pedra luminosa |
| Gelo | Gelo compactado |
| Relâmpago | Barra de cobre |
| Natureza | Folhas de carvalho |
| Necromancia | Osso |
| Invocação | Pérola do Ender |
| Tempo | Relógio |
| Vazio | Fragmento de eco |
| Água | Fragmento de prismarinho |
| Vento | Pena |

A transformação preserva nome, encantamentos, dano, cores escolhidas e outros
componentes da peça. Uma peça de estudante sem cor escolhida assume a paleta nova.
As receitas de tingimento existentes continuam disponíveis: corante ao lado altera
o tecido; corante diretamente abaixo altera o acabamento; corante diretamente
acima altera os acessórios tingíveis. Flores, folhas, bolsas, ossos, penas e
ornamentos podem receber outra cor independentemente do tecido. O mostrador do
relógio, fungos e fragmentos minerais conservam suas texturas naturais.
Branco é uma cor válida; o valor interno -1 significa conservar a cor natural.
As receitas elementais são
desbloqueadas no livro de receitas ao obter a peça de estudante correspondente.

## Recursos e construção

Natureza, Gelo e Vento usam `textures/models/armor/concept/cloth.png` e
`details.png`, com versões `cloth_gray.png` e `details_gray.png`, no namespace
`arcanum`. Os demais conjuntos e as quatro peças de estudante usam a textura
original `irons_spellbooks:textures/models/armor/wizard.png`. A animação
compartilhada continua no Iron's instalado. Os acessórios anteriores referenciam
texturas originais do Minecraft, sem embutir os arquivos vanilla. Os 56
ícones de inventário são renderizações de cada peça real, em quatro camadas,
com uma variante para a cor dos acessórios. A malha dos modelos deriva da
geometria Wizard do Iron's 3.16.3, mantendo os ossos de equipamento e a resolução
UV correspondente aos seus atlas, preservando os ossos nativos de equipamento e animação.
Crédito da referência: Iron431 e colaboradores, Iron's Spells 'n Spellbooks.
Os símbolos foram gerados com a ferramenta ImageGen embutida; o prompt exato está
em `docs/ART_PROMPT.md`. A imagem-fonte foi preservada em
`inspection/elemental-sigils-imagegen-source.png`; o processo de recorte e
redimensionamento está em `tools/package_elemental_art.py`.
Os rascunhos anteriores permanecem preservados nas pastas de inspeção do
workspace. O projeto de entrega inclui a prévia atual e a origem dos atlas aprovados.

O arquivo compilado substitui o Arcanum anterior quando instalado; usa o mesmo
modId e não deve ser carregado junto de outra versão de Arcanum. Esta entrega
fica em um diretório próprio e não altera o perfil Minezinho automaticamente.

Para recompilar, mantenha os JARs externos em `local-mods` e use
`& .\scripts\Build.ps1 -Tasks @('build')` em PowerShell. Os geradores e verificadores
ficam em `tools`. Para regenerar o visual, execute `generate_elemental_models.py`,
`render_elemental_item_icons.py` e `preview_elemental_robes.py`, nessa ordem.
A prévia requer Pillow e numpy. O teste de servidor é isolado:
`& .\scripts\Build.ps1 -Tasks @('runDedicated','-PstartupProbe=true')`.

Validação funcional da revisão 0.4.13: compilação Java e servidor isolado passaram
4.496 verificações de receitas, escolas, bônus, três cores independentes,
oito combinações de tingimento dos novos conjuntos, preservação dos componentes
e codecs. O registro fica em `docs/ELEMENTAL_CONCEPT_ROBES_SERVER_VALIDATION.log`.
A validação visual usa a prévia 3D dos arquivos reais; uma sessão no cliente
Minecraft ainda não foi executada nesta revisão. Os resultados finais de malha
e ícones serão registrados após a revisão visual. O verificador
de recursos registra seu resultado em `inspection/elemental-robes/resource-verification.json`.
