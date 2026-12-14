# Arcanum 0.4.3 — integração Iron

Minecraft 1.21.1, NeoForge 21.1.257, Iron’s Spells ‘n Spellbooks 3.16.3.
Namespace `arcanum`; pacote privado `0.4.3`.

## Novidades desta versão

A **Fireball original do Iron’s**, `irons_spellbooks:fireball`, agora recebe
ajustes próprios de Tamanho, Velocidade e Alcance. Segure um grimório Iron
contendo essa magia, use **Shift + botão direito**, selecione a página,
ajuste e aguarde **Salvo**. Equipe o livro no Curios e conjure pela roda
e tecla nativas. A origem ajustada fica 0,35 bloco abaixo da posição nativa,
preservando a direção da mira. Trocar ou editar o livro durante a carga
invalida essa conjuração.

O custo, o dano base, o cooldown, o impacto e as configurações de destruição
da Fireball original continuam nativos. Seus ajustes são separados dos de
`arcanum:fireball`; os pergaminhos mantêm geometria e custo originais.
A fórmula de mana e o impacto sem destruir terreno descritos abaixo
pertencem somente à Bola de Fogo Arcanum.

A **cor pessoal é criada automaticamente** e salva por UUID no mundo;
cores antigas recuperadas e escolhas já salvas têm prioridade. A paleta
conserva 11 cores e não define afinidade elemental. A cor está integrada
à Fireball original, por livro ou pergaminho, e aos indicadores de área
de Cleanse, Fortify, Scorch e Healing Circle. Outras famílias permanecem
pendentes. `/arcanum cor` é somente uma ferramenta de desenvolvimento.

As magias Arcanum disponíveis para teste são:

- `/arcanum testar fireball`: Bola de Fogo Arcanum.
- `/arcanum testar crush`: Bola de Fogo e Esmagar.
- `/arcanum testar hurricane`: Furacão, Furacão de Fogo e Bola de Fogo.
- `/arcanum testar fire_hurricane`: o mesmo livro com Furacão de Fogo primeiro.

Cada comando cria um livro novo. Equipe-o no Curios e selecione a magia na
roda do Iron’s. Esmagar marca a posição e prepara uma queda; o alvo pode
escapar. O furacão nasce pequeno, cresce em movimento, atrai criaturas,
faz subir em espiral e libera no topo. Absorver uma bola de fogo transforma
o campo existente em Furacão de Fogo.

A aba Arcanum mantém as 60 peças de traje por um único caminho, corrigindo
a duplicação que impedia sua abertura. Nesta migração, o furacão ainda não
aplica forças ao Sable/Aeronautics, não recolhe blocos e não incendeia terreno.
Vento contínuo e esfera protetora permanecem nos projetos legados.
Catálogo por jogador, seleção sem slot físico e conhecimento exigido pela
PST são etapas seguintes; não estão implementados nesta versão.

A compilação conjunta está registrada em `docs/RELEASE_0_4_3.json`.
Inicialização dos novos mixins, multiplayer, shaders e aparência em jogo
continuam pendentes. Não substituir o addon com o Minecraft aberto.

## Piloto da Bola de Fogo Arcanum

O primeiro grimório contém `arcanum:fireball` e usa a conjuração, animações LONG,
reserva de mana e cooldown do Iron’s. Sua entidade própria reutiliza em tempo
de execução o modelo, o núcleo, a chama animada, fumaça, explosão e sons do
Iron’s instalado. Os JARs originais continuam como dependências externas.
Com o grimório Arcanum equipado, a interface mostra a reserva Iron usada por
essa magia e oculta a barra Ars que poderia aparecer ao mesmo tempo.

## Como testar

1. No criativo, pegue o livro na aba **Arcanum**; com comandos habilitados,
   também pode usar `/arcanum testar fireball`.
2. Segure o Grimório Arcanum e use **Shift + botão direito** para abrir o editor.
3. Ajuste **Tamanho**, **Velocidade** e **Alcance**. Aguarde a confirmação
   **Salvo** do servidor antes de trocar o livro. Cada livro guarda seus ajustes.
4. Em **Opções → Controles**, procure as ações do **Iron’s** e atribua teclas a
   **Conjurar magia de grimório** e **Roda de magias**. No Minezinho essas ações
   estavam sem tecla atribuída. Escolha teclas livres para o seu modpack.
5. Equipe esse livro no slot de grimório do **Curios**. Selecione Bola de fogo na
   roda e use sua tecla de conjuração. O preparo padrão dura 40 ticks (2 segundos); cancelar
   o preparo não lança o projétil nem cobra o custo de conclusão.
6. O comando pode criar outro livro, com ajustes independentes. No modo
   sobrevivência, confirme que a mana disponível cobre o valor exibido.

O atalho adicional **Editar grimório Arcanum** pode ser atribuído nos controles.
Sem livro próprio na mão, esse atalho edita o livro equipado no Curios.

## Contrato do piloto

- Tamanho: 0,5× a 2×; escala do corpo, colisão e raio do impacto.
- Velocidade: 0,5× a 2×.
- Alcance: 0,5× a 3×, medido como distância percorrida e independente da velocidade.
- Todos variam em passos de 0,1× e começam em 1×.
- Preço: `ceil(manaBaseIron * (0.5 + 0.5 * tamanho² * velocidade * alcance))`.
  O padrão preserva o custo nativo; custo base legítimo zero continua zero.
- Livro, nível e revisão ficam congelados no início do preparo. O servidor
  revalida o estado antes do único débito e rejeita uma conclusão incompatível.
- O dano central e o cooldown são os da Fireball nativa configurada pelo Iron’s.
- O impacto utiliza dano e arte de explosão, sem modificar o terreno.

## Integração

`tuning` controla persistência, protocolo, cotação e commit de mana. `spells`
controla preparo, projétil e impacto. `client/grimoire` recebe confirmação do
servidor e desenha o editor. O núcleo registra essas partes uma vez, cria o
grimório e oferece o comando de teste. O pequeno mixin de ícone redireciona
somente a Fireball Arcanum para o recurso do Iron’s instalado.

Este módulo inicia a migração mecânica para Iron’s e não depende do Ars para
compilar. Os pacotes legados de vento, furacão, Bastião e outros poderes estão
preservados em seus projetos e backups para as próximas adaptações.

A compilação final e a instalação são registradas em `docs`. O instalador faz
backup e permite recuperar o addon anterior; não edita mundos, configurações,
mods originais nem addons de terceiros. Esta entrega não inicia Minecraft nem
repete as baterias de testes anteriores; a validação em jogo fica explicitamente
pendente para o teste local do piloto.
