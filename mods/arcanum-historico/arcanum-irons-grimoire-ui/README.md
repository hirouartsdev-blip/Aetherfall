# Arcanum: revisão isolada da interface do grimório Iron's

Esta cópia compila somente a interface cliente e os contratos congelados necessários à revisão. Não é um addon instalável e não substitui o pacote do integrador.

Os JARs originais em `local-mods` são dependências externas, ignoradas pelo Git. Nenhuma arte do Iron's será copiada para o addon. Fontes, patches e recursos da implementação Ars permanecem em suas cópias anteriores.

Posse da frente UI: `dev.arcanum.irons.client.grimoire`, um entry point cliente e documentação própria. Backend, componentes, custo, conjuração e regras de alvo pertencem às outras frentes.

## Entrega da interface

Os três arquivos em `src/main/java/dev/arcanum/irons/client/grimoire` estão compilados. A tela usa páginas, descritores e cotação do servidor, consulta os recursos do Iron's em runtime e salva pelo protocolo do backend. O grimório segurado é editado; a conjuração continua usando o livro equipado, conforme as regras das outras frentes.

O integrador registra `GrimoireClientEntry.register(modBus)` somente no cliente. A ação do livro chama `GrimoireClientEntry.open()`. O atalho adicional começa sem tecla atribuída. O JAR desta cópia serve apenas como prova de compilação.

Veja `docs/GRIMOIRE_UI_HANDOFF.json` para hashes, recursos, limites e roteiro manual. Nenhum teste automatizado, cliente Minecraft ou captura foi executado nesta frente.
