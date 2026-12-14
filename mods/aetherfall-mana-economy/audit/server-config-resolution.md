# Resolução da configuração SERVER nesta versão

Conferência somente leitura em 18/10/2026, usando os artefatos locais efetivamente usados pelo ambiente isolado: NeoForge 21.1.259 e FancyModLoader 4.0.45.

- `ServerLifecycleHooks.handleServerAboutToStart` chama `ConfigTracker.loadConfigs(SERVER, FMLPaths.CONFIGDIR.get(), getServerConfigPath(server))`.
- `getServerConfigPath` retorna a pasta `serverconfig` do mundo. O próprio arquivo de explicação dessa pasta descreve seu papel como substituição opcional da configuração da instância.
- `ConfigTracker.resolveBasePath` escolhe a pasta de substituição somente quando nela já existe o arquivo de mesmo nome; caso contrário, usa a pasta base `config`.
- Quando o arquivo base está ausente, `setupConfigFile` copia o modelo da pasta `defaultconfigs`, caso exista, ou grava os valores padrão da especificação do mod.

Portanto, o destino padrão do pacote é `config/aetherfall-mana-server.toml`. Um arquivo `serverconfig/aetherfall-mana-server.toml` existente no mundo tem prioridade. `defaultconfigs` é uma origem de modelo para criar um arquivo ausente, sem propagação automática para todos os mundos.

A observação do ambiente isolado confirmou a geração de `run-smoke/config/aetherfall-mana-server.toml`. Nenhuma configuração da instalação de produção foi alterada para esta conferência.
