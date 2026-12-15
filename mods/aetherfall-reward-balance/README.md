# Aetherfall — Balanceamento de Recompensas

Mod separado para Minecraft 1.21.1 / NeoForge 21.1.259. Atua na criação de recompensas; não altera mana, atributos dos jogadores, magias, receitas ou portais. Os testes são executados em cópias isoladas.

Atualização de 19/10/2026: a versão **0.1.2** corrige a recursão ao consultar um baú cuja geração o Lootr cancelou para conversão posterior. Foi instalada no perfil Aetherfall 2.0 com backup do JAR 0.1.1 e sem alterar configurações ou mundos. O JAR final passou por 43 verificações em servidor isolado e 123 verificações de orçamento/persistência. A retomada do mundo do usuário ainda precisa ser verificada no jogo. Veja [instruções da correção](delivery/hotfix-0.1.2/LEIA-ME.txt), [validação](delivery/hotfix-0.1.2/validation.json) e [recibo de instalação](delivery/hotfix-0.1.2/installation.json). Os relatórios anteriores abaixo descrevem as rodadas originais de desenvolvimento.

A configuração reduz a disponibilidade original de magia pronta: fora das expedições, preserva 3% das recompensas mágicas menores, 2% das fortes e 0,5% das excepcionais. Esses números são retenções condicionais: um item que já aparecia em 10% dos sorteios passa, aproximadamente, a 0,2% se for forte e não houver outras condições. Não são chances absolutas por baú ou vila.

Cada expedição admite até **10 unidades** mágicas entre todos os jogadores e fontes: no máximo 5 fortes, contando até 2 excepcionais; as menores também têm limite de 5. O teto não garante prêmio. Um conjunto possível é 5 menores, 3 fortes e 2 excepcionais. O conteúdo e a ordem de exploração podem fazer a dungeon entregar menos.

As duas essências `irons_spellbooks:arcane_essence` e `irons_spellbooks:cinder_essence` possuem proteção anterior a todas as regras. Comida e materiais comuns não sofrem sorteio adicional. Os itens já conquistados e inventários antigos do Lootr não são varridos.

Leia `docs/CONFIGURACAO.md`, `docs/AUDITORIA.md`, `docs/INTEGRACAO.md`, `docs/ALTERACOES-E-REVERSAO.md` e `reports/VALIDACAO.md`. As planilhas CSV e o índice JSON permitem examinar IDs, fontes, pesos e variantes. A situação dos testes e suas limitações está em `reports/VALIDACAO.md`.

O pacote contém o JAR, fonte e configuração. Não contém os JARs dos outros mods, mundos ou cópias de arquivos privados do perfil. O pacote original e seu instalador são destinados a cópias de teste; a instalação pontual de 0.1.2 está registrada separadamente no recibo acima. Use uma cópia do perfil, com Minecraft fechado, antes de qualquer instalação manual.

Para recompilar: Java 21 e `gradlew build acceptance`. As APIs exatas de Iron's Spells e Lootr utilizadas para compilação devem ser disponibilizadas pelo responsável em `local-mods/`; os nomes e hashes constam de `DEPENDENCIAS.json`. Os testes completos exigem os mods do perfil e os recursos de teste criados pelos scripts. Estes recursos artificiais nunca devem ser instalados em um mundo de jogo.
