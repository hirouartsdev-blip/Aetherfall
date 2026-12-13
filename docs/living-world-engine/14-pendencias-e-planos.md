# 14 — Naves: estado atual, pendências e planos

Atualizado em 2026-12-13. Complementa o [13-naves.md](13-naves.md).

## Feito nesta etapa

- **Trabalho dos outros chats juntado** (2026-12-13): `captain-helm-anim` (timão animado, reabastecimento nas vilas
  da facção, acampamento de abastecimento, tripulação trabalhando em terra), `lwe-guardas-bombados` e
  `living-world-engine-phase-1` (vilas, guardas, mineração, construções, estradas, vigia).
  - Integração das naves: a missão espera enquanto a nave reabastece e depois volta à rota; o reabastecimento não
    começa com a corda em uso por uma missão (descarga, passageiros).
  - Com a regra nova da corda, quando a nave para para reabastecer ou acampar desce todo mundo, inclusive o capitão
    e quem gira a manivela.

- **Chão da Starter:** o Sable perdia os barris (o chão do convés), alçapões e outros blocos ao montar e ao
  carregar a nave; agora a nave os recoloca logo depois. Era isso que derrubava a tripulação.

- **Starter (2 lugares) e Akis.** Os dois modelos foram adaptados à tripulação:
  - Controles por nave em `ship_layouts/*.json` (`helm_controls`: queimador, aceleração, ré, posto do capitão,
    proa, `turn_assist`, `max_crew`).
  - Frequência própria de redstone link por nave, para duas naves do mesmo modelo não se atrapalharem.
  - Ajuda de giro: o leme desses modelos não age no Sable, então a nave gira pela física.
  - Quem pisa num banco do Create não fica mais preso nele.
- **Missões** (`/lwe ship <id> mission ...`):
  - `patrol`: patrulha.
  - `cargo`: cargueiro, com a carga reposta na primeira parada.
  - `transport`: leva villagers de cidade em cidade.
  - `trade`: mercador.
  - `/lwe ship <id> escort <líder>`: uma nave escolta a outra.
- **Contrato do jogador:**
  - Quem está a bordo de uma nave em missão recebe a oferta `/contrato aceitar`.
  - O jogador vai como soldado, não como piloto.
  - Pagamento ao chegar: 3 esmeraldas ou mais, conforme a distância, e +1 por inimigo abatido.
  - Quem passa mais de 60 s longe da nave perde o contrato.
- **Mercador:** a Starter faz o papel de nave do comerciante.
  - Ao chegar, o comerciante desce pela corda, ou a nave desce devagar até perto do chão.
  - Os jogadores negociam com `/mercador` e `/mercador trocar <n>`.
- **Corda para todos:** qualquer tripulante desce e sobe, inclusive o capitão.
  - Numa nave de dois, o capitão vai no gancho.
  - Quem gira a manivela baixa a corda, trava a manivela e desce por último.
  - Na volta, ele destrava a manivela, sobe primeiro e puxa o gancho com quem ficou.
  - A Akis recebeu uma segunda forma de instalar a corda, porque o casco dela é mais largo que o convés.
- **Rede de segurança:** quem escorrega da nave se agarra e sobe de volta ao posto, em vez de cair até morrer.
- **Reinício do servidor no meio da ancoragem:**
  - A nave volta à altitude de cruzeiro, que agora fica salva.
  - Quem ficou em terra sobe de volta sozinho.

## Testado no jogo

| Teste | Resultado |
|---|---|
| Starter e Akis voam, giram e chegam ao destino | ok |
| Missão de carga (Starter e Akis) | ok |
| Escolta (uma nave segue a outra) | ok |
| Contrato: oferta, aceite, abate contado, 4 esmeraldas pagas na chegada | ok |
| Instalação da corda na Akis | ok |
| Corda nos modelos antigos (`airship`) | ok |
| Starter: os dois descem (capitão no gancho, o da manivela por último) e voltam (o da manivela sobe primeiro e puxa o gancho), sem quedas | ok |

## Pendências (ainda não verificadas ou com defeito)

1. **Ciclo completo da corda na Akis** e a **missão de transporte**: os passageiros descem e ficam na cidade.
2. **Fluxo do mercador** de ponta a ponta: o primeiro teste perdeu a nave na descida rápida, que já foi trocada
   por uma descida lenta.
3. **Reinício do servidor:** a operação da corda em andamento não é salva.
   - Hoje a nave só volta a subir, e quem estava em terra sobe de volta.
   - O ideal seria retomar a operação de onde parou.
4. `run/config/livingworld-server.toml` com `engage=false` é só para teste e não vai para o repositório.

## Planos futuros

- **Bestas e armaduras para a tripulação:** besteiros atirando em monstros no chão, mais um grupo de desembarque
  com espadas.
- **Tática sem munição:** falta decidir entre recuar ou abordar no corpo a corpo. A decisão é sua.
- **Estudo do terreno pelo capitão:** escolher a rota e a altitude olhando mais adiante.
- **Facções usando os modelos novos:** hoje a Starter e a Akis só aparecem pelo comando.
- **Carvão, munição e carga** vindos do estoque da facção, em vez dos comandos provisórios.
- **Teste de 1 hora** com várias naves em missão, **vídeo da batalha** e a **documentação final**.
