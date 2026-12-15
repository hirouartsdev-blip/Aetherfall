# Arcanum — piloto Iron

Minecraft 1.21.1, NeoForge 21.1.257, Iron’s Spells ‘n Spellbooks 3.16.3.
Namespace `arcanum`; pacote privado `0.4.0`.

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
