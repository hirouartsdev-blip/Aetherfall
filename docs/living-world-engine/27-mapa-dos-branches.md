# 27 — Mapa dos branches no GitHub (o que está onde, o que ficou de fora)

Conferido em 2026-12-17 pelo chat Diálogo, comparando cada branch com `claude/clever-ritchie-p9qhdb` (o branch
que junta vilas, combate e naves). "Fora" = commits que não estão em nenhum dos branches de trabalho de hoje.

## Ficaram de fora (precisam ser juntados)

| Branch | Último commit | O que tem | Situação |
|---|---|---|---|
| `claude/lwe-mundo-vivo` | 15/12 | **Painel de conversa** (retrato do NPC ao vivo, humor, botões 1–9, "Quais as novidades?", "Conte da vila", "O que pensa de mim?"), `/lwe conversa demo` | ✅ **Juntado no `claude/lwe-dialogo`** (17/12): a conversa automática e o porteiro usam este painel |
| `claude/lwe-combate-tatico` | 15/12 | 12 commits de combate: mago atrás da parede de escudos, defesa segura a posição e só avança quando o inimigo chega, ataque em formação, magos usam todas as magias do Iron's sem ferir aliados, Simply Swords com todas as armas, conjuração com a animação do jogador, mira natural do Zoltraak, golem aliado na frente com reserva, cena "arsenal", testes `PostureTest` e `SpellUseTest` | ⚠️ **Ainda fora de todos** (nem no `clever-ritchie`, nem no `lwe-combate-pack`). Quem deve juntar: chat de combate (`claude/lwe-combate-pack`), com cuidado para não estragar a IA de combate |

## Branches de trabalho de hoje (cada chat junta no seu)

| Branch | Chat | À frente do `clever-ritchie` |
|---|---|---|
| `claude/clever-ritchie-p9qhdb` | Naves (base de todos) | — |
| `claude/lwe-dialogo` | Diálogo (este) | conversa automática, porteiro, convite falso, + painel do `lwe-mundo-vivo` |
| `claude/lwe-goblins` | Goblins | alvo único, pistas da casa, festa a pé com porteiro, `/lwe goblins` |
| `claude/lwe-combate-pack` | IA de combate | aventureiros e masmorras, magos curam, guardas sentados corrigidos |
| `claude/lwe-vilas-v2` | Vilas | muralhas levantadas pela vila |
| `claude/lwe-ogros-musica` | Ogros e música | ainda não está no GitHub |
| `claude/lwe-familias` | Famílias | ainda não está no GitHub |

## Antigos, já incluídos no `clever-ritchie` (nada a fazer)

`claude/captain-helm-anim`, `claude/great-ramanujan-j45teh`, `claude/living-world-engine-phase-1-kpfpn4`,
`claude/lwe-economia-diplomacia`, `claude/lwe-guardas-bombados`, `claude/lwe-integracoes`, `claude/lwe-vilas-v1`,
`claude/mods-codigo-fonte`.

## `main`

Outra história (sem base comum com os branches do mod): o **launcher** (Go), as configs do pack e os jars do pack
(Aether Golems, minezinho dragons, Distant Horizons). Não tem código do Living World. Não precisa juntar com os
branches do mod.

## Como conferir de novo

```bash
git fetch --all
for b in $(git branch -r | grep -v HEAD); do
  echo "$b: $(git cherry origin/claude/clever-ritchie-p9qhdb $b | grep -c '^+') commits fora"; done
```
`git cherry` compara pelo conteúdo (pega também o que entrou por cherry-pick).
