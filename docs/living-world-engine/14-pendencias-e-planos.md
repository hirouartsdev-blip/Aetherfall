# 14 — Naves: estado atual, pendências e planos

Atualizado em 2026-12-13. Complementa o [13-naves.md](13-naves.md).

## Feito nesta etapa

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

## Pendências (ainda não verificadas ou com defeito)

1. **Ciclo completo da corda na Starter:** todos descem e, na volta, o da manivela sobe primeiro.
   - Na última tentativa, a nave estava baixa demais e "não consegui amarrar a corda".
   - Investigar o `FreeRope.tie` quando o gancho já começa no chão.
2. **Tripulantes num laço de "escorregou e se agarrou"** na Starter (a cada ~1 s).
   - Existe um log de diagnóstico com a posição e o posto do tripulante.
   - O próximo passo é ler esse log para descobrir por que o posto fica acima do vazio.
3. **Ciclo completo da corda na Akis** e a **missão de transporte**: os passageiros descem e ficam na cidade.
4. **Fluxo do mercador** de ponta a ponta: o primeiro teste perdeu a nave na descida rápida, que já foi trocada
   por uma descida lenta.
5. **Reinício do servidor:** a operação da corda em andamento não é salva.
   - Hoje a nave só volta a subir, e quem estava em terra sobe de volta.
   - O ideal seria retomar a operação de onde parou.
6. `run/config/livingworld-server.toml` com `engage=false` é só para teste e não vai para o repositório.

## Planos futuros

- **Bestas e armaduras para a tripulação:** besteiros atirando em monstros no chão, mais um grupo de desembarque
  com espadas.
- **Tática sem munição:** falta decidir entre recuar ou abordar no corpo a corpo. A decisão é sua.
- **Estudo do terreno pelo capitão:** escolher a rota e a altitude olhando mais adiante.
- **Integrar o outro chat** (branch `claude/captain-helm-anim`): animação do capitão no timão e mudanças no
  `shoreLeave` do `ShipRope`.
  - Vai dar conflito com o código da corda desta branch.
  - Ele planeja um sistema de carga e moeda (`ShipCargo`) que se sobrepõe às missões de carga e ao mercador daqui.
  - Combinar antes de juntar.
- **Facções usando os modelos novos:** hoje a Starter e a Akis só aparecem pelo comando.
- **Carvão, munição e carga** vindos do estoque da facção, em vez dos comandos provisórios.
- **Teste de 1 hora** com várias naves em missão, **vídeo da batalha** e a **documentação final**.
