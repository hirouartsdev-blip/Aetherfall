# 26 — Conversa automática com NPCs, porteiro goblin e convite falso

Itens **13.1** e **13.2** da [lista 19](19-o-que-falta.md), seguindo o plano [25](25-plano-goblins-ogros-dialogo.md).
Branch: `claude/lwe-dialogo`.

## O que o jogador vê

- Um NPC que **tem motivo** vem andando até o jogador (navegação normal, sem teleporte). Quando chega, a câmera
  vira devagar e deixa os olhos do NPC **na parte da tela acima do painel** (o painel nunca cobre ele), e abre o
  **painel de conversa do `claude/lwe-mundo-vivo`** (retrato, humor, botões 1–9). O NPC fica de frente para o
  jogador a conversa toda, mesmo se o jogador andar em volta. A câmera centraliza assim em qualquer conversa do
  painel, também na de clique.
- Se o NPC **não quer falar** (rancor, medo, ocupado, em combate, de serviço), **nada acontece**: sem painel, sem
  câmera, sem o NPC sair do que estava fazendo.
- A conversa acaba quando o **NPC encerra** ou quando o jogador escolhe **"Deixa pra lá"** (ou aperta Esc).
  Andar uns blocos não encerra.
- Depois de "Deixa pra lá", **o mesmo NPC não volta a puxar conversa** por 10 minutos, e nenhum outro NPC puxa
  conversa nos 45 segundos seguintes. Se o jogador quiser, ainda pode clicar no NPC.
- A câmera **sempre volta** a ser como era: o mod não mexe na direção do jogador, só no desenho da câmera, que volta
  suave para o lugar no fim (também em erro, desconexão ou troca de mundo). Quem não quiser a câmera virando desliga
  em `config/livingworld-client.toml` (`[conversa] camera = false`).

### Motivos que já existem (usam a memória e as relações de verdade)

| Assunto | Quem vem | Quando |
|---|---|---|
| `greet` | NPC **amigo** (gratidão ou confiança na memória dele) e sociável | no máximo 1 vez por dia de jogo; cumprimenta e conta uma notícia real da crônica |
| `reunion` | o goblin enganado pelo convite falso | só se a memória dele tem o caso; "VOCÊ! Você ser aquele humano do convite de batata!" **só se foi batata** (pão vira "convite de pão"; item desconhecido vira "convite falso"); repete no máximo a cada 3 dias |
| `porter` | o porteiro da festa goblin | quem chama é o chat Goblins (o dono chega na porta) |

## Porteiro e convite falso (falas exatas do dono)

Goblin: "Você não foi convidado 😡". Opções (só as que são verdade):
"Essa é a minha casa" → "Mas o clube goblin alugou ela" → "Eu não aluguei nada 🤨" → "Então você ser dono do clube?";
"Sai da frente eu vou entrar" → "Você precisar de convite para entrar!";
"Eu trouxe comida" (só com comida no inventário) → "AGORA VOCÊ SER CONVIDADO!";
"Eu sou o músico que contrataram" (só se a contratação estiver registrada) → "Você saber tocar flauta com o nariz?"
→ "Sei sim." (única fala de ligação que não é do dono) → "AGORA VOCÊ SER CONVIDADO!";
"Eu tenho o convite (mostrar item)" → o jogador escolhe um item real do inventário (com ícone) → convite falso:
"Pera, ter um convite… quero dizer, ah sim, isso realmente ser o convite." → "Me parece que você não tem um convite."
→ "Eu deixei ele aqui em algum lugar. Cadê… cadê…" → "Sem convite você não pode participar." →
"Droga, droga, tá bom eu vou pra casa, nem queria participar mesmo." e o goblin **vai a pé** para o centro da vila dele.

- Mostrar o item **não gasta nada**. O servidor confere a cada passo se o item ainda está no mesmo espaço.
- A memória guarda o **id do item de verdade** (`minecraft:potato`) em `TalkMemory` (vai para o save; save antigo
  carrega vazio).
- "Eu trouxe comida" não tira a comida do jogador (não é "dar"; quem quiser que os goblins comam faz isso na festa).

## Segurança (falha fechada)

| Caso | O que acontece |
|---|---|
| Desconexão, morte, troca de dimensão | a conversa acaba na hora, o NPC é solto, a tela fecha |
| NPC morre, é removido ou descarrega | idem |
| NPC atacado ou chamado para lutar | o NPC encerra |
| NPC não consegue chegar em 30 s, ou o motivo deixou de valer | desiste **sem** mostrar nada |
| Erro num roteiro, tela que não abre, pacote estranho | encerra com `ERROR`, fecha a tela, câmera volta |
| Pacote repetido ou atrasado | ignorado (número de sequência) |
| Jogador sem o mod no cliente | nunca entra numa conversa |
| Servidor reinicia | conversas não vão para o save: tudo começa do zero |
| NPC em posto de combate (`CombatBrain.holdsPosition`), de serviço (nave, portão) ou com alvo | nunca sai para conversar |

## Comandos (OP)

- `/lwe conversa status` — quem conversa com quem e as últimas que acabaram (com o motivo).
- `/lwe conversa iniciar <assunto> <jogador> [andar]` — o NPC mais perto puxa conversa (com `andar`, vem a pé).
- `/lwe conversa porteiro <jogador>` — o goblin mais perto (até 32 blocos) vem a pé e faz o papel de porteiro (teste).
- `/lwe conversa encerrar <jogador>`.

## API para os outros chats (pacote `dev.aetherfall.lwe.talk`)

```java
// 1) Registrar um assunto uma vez (ex.: no construtor do seu módulo):
Conversations.register("ogre_cat", new ConvoScript() {
    public boolean wants(Ctx c) { return gatoSumiuDeVerdade(c); }   // false: nada aparece
    public Step open(Ctx c) {
        return Step.npc("Você perder bicho pequeno? Ogro ver coelho de orelha pequena.")
                .option("what", "Que coelho?");                    // "Deixa pra lá" entra sozinho
    }
    public Step choose(Ctx c, String id) {                         // roda no servidor
        if (id.equals("what")) return Step.npc("...").said("Que coelho?").end();  // end(): o NPC encerra
        return null;                                               // opção que não vale: a tela fica como está
    }
});
// 2) Começar:
Conversations.start(player, npcBody, "ogre_cat", true);   // true = vem a pé; false = só se já estiver perto
Conversations.startInPlace(player, npcBody, "porter");    // não mexe no posto do NPC (porteiro na porta)
// 3) Ou deixar o NPC vir sozinho quando tiver motivo (detector a cada 2 s, NPCs livres a até 14 blocos):
Conversations.addReason((player, npc, persona, sim, now) -> motivo ? Optional.of("ogre_cat") : Optional.empty());
// 4) Saber do fim:
Conversations.onEnd((session, ctx) -> { /* session.topic(), session.endReason() */ });
```

`Ctx` tem `player`, `npc` (PersonaBody), `persona`, `sim`, `now()` e `state` (guarda o que quiser entre as páginas).
Opção de item: `.option(id, texto, "minecraft:potato")` (o painel mostra o nome do item no idioma do jogador).

Porteiro (chat Goblins): `PorterScript.worldHandler = (ctx, outcome) -> { ...; return true; }` troca o que acontece
no mundo depois (`LET_IN`, `WENT_HOME`, `LEFT`); devolvendo `true`, o padrão daqui (passo para o lado / ir a pé
para a vila) não roda. `PorterScript.hired` (jogador contratado como músico) é do chat Ogros e música; padrão: ninguém.

## Onde está no código

- `lwe-sim/.../talk/ConversationBook.java` — sessão (estados `IDLE → EVALUATING → APPROACHING → ACTIVE → ENDED →
  COOLDOWN → IDLE`, uma por jogador, espera, sequência). Testes: `ConversationTest` (21).
- `lwe-sim/.../talk/PorterTalk.java` — porteiro e convite falso (falas exatas, opções verdadeiras).
- `lwe-sim/.../talk/TalkMemory.java` — casos lembrados com o item real (no save, dentro de `law`).
- `lwe-neoforge/.../talk/Conversations.java` — servidor: começa, valida, encerra, limpa, detector, NPC vindo a pé.
- `ConvoNet` (pacotes), `ConvoScript` (roteiro), `GreetScript`, `PorterScript`, `NpcWalks`, `ConvoCommands`.
- `lwe-neoforge/.../client/ConvoClient.java` (câmera e ligação com o painel) e `DialogueScreen.java` (o painel do
  `lwe-mundo-vivo`, que agora também mostra a conversa automática).
- GameTests: `ConvoGameTests` (porteiro com batata, "Deixa pra lá", limpeza, NPC sem vontade, NPC vindo a pé).

## Testes e resultado (2026-12-17)

- `lwe-sim`: **301 testes, 0 falhas** (21 novos em `ConversationTest`).
- GameTests: os **5 de conversa passaram** (porteiro com batata, "Deixa pra lá" sem reabrir, limpeza em
  morte/saída/troca de mundo/NPC removido, NPC sem vontade não abre nada, NPC vem a pé e só então abre). Na mesma
  rodada falhou 1 teste de combate que já falhava às vezes antes (`onthegroundthelookoutdoesnotreachasfar`); a
  conversa não mexe no vigia.
- Cliente de verdade (tela virtual, fotos abaixo): o goblin vem a pé, a câmera vira e põe ele acima do painel,
  ele fica de frente quando o jogador anda, o convite falso vai até o fim, a batata continua no inventário, o goblin
  sai andando e a câmera volta. Na conversa de clique (Marta, `/lwe conversa demo`) a câmera também centraliza.

| | |
|---|---|
| ![porteiro](img/conversa/04-porteiro.jpg) | ![andei e ele me olha](img/conversa/04b-andei-e-ele-me-olha.jpg) |
| ![mostrar item](img/conversa/07-mostrar-item.jpg) | ![vou pra casa](img/conversa/10-vou-pra-casa.jpg) |
| ![câmera voltou](img/conversa/11-camera-voltou.jpg) | ![clique: Marta me olha](img/conversa/14-clique-ele-me-olha.jpg) |

Limitações conhecidas: o painel não mostra o ícone do item (só o nome); o 😡 e o 🤨 aparecem como carinha simples
(a fonte do Minecraft não tem emoji colorido); NPC colado no jogador (menos de 1 bloco) aparece grande demais.
