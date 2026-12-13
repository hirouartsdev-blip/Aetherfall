# 07 — Proposta: Aeronautics Horizons (mod separado)

Ideia sua: renderizar as naves do Sable de longe, como o Distant Horizons faz com o terreno.

## O que já existe

| Mod | Licença | Abordagem | Problema |
|---|---|---|---|
| [SSRD](https://modrinth.com/mod/ssrd) (~500 mil downloads) | All Rights Reserved | Reescreve o render do Sable e **força o carregamento** de chunks | Viola a regra 16. Bug conhecido de naves aparecendo através do LOD com shaders. Código não reaproveitável. |
| [Sable: Far and Wide](https://modrinth.com/project/sable-far-and-wide) | MIT | Aumenta a distância de render **e de simulação** | Simular naves longe custa caro no servidor. |

## Fatos verificados

- O Sable só envia a nave ao cliente dentro de `sub_level_tracking_range` (configuração do servidor).
- Quando os chunks descarregam, a nave é congelada e salva (`SubLevelHoldingChunkMap`).
- O Distant Horizons 3.3.4 (variante "cubic") tem uma API pública de render: `IDhApiCustomRenderRegister` e `IDhApiRenderableBoxGroup` (grupos de caixas com cor, material, origem móvel, luz e sombreamento), desenhados **dentro do passe do DH**, com neblina, profundidade e shaders tratados pelo próprio DH.
- **Limitação:** as caixas são alinhadas aos eixos, e o grupo só translada (`setOriginBlockPos`). A API não tem rotação.

## Desenho proposto

1. **Servidor (leve):** quando uma nave é montada ou muda de blocos, gera um **modelo LOD**: os blocos são agrupados em caixas grandes, com a cor do bloco no mapa, ficando com poucos KB. O modelo é enviado **uma vez** a cada jogador no alcance distante, e depois só a pose, a 2–5 Hz.
2. **Naves congeladas** continuam visíveis na última pose conhecida, sem carregar nada.
3. **Cliente:** a translação é aplicada todo frame. Para a rotação, o modelo é re-voxelizado na resolução do LOD quando o ângulo muda o suficiente. A 500 blocos, um voxel de 2 blocos ocupa cerca de 1 pixel, então o resultado tem o mesmo visual do DH.
4. **Gancho opcional para o Living World Engine:** frotas abstratas publicam posições virtuais, então você vê a frota de longe mesmo que ela só exista como dado. O Aeronautics Horizons **não depende** do LWE.

## Riscos

- Usa classes internas do Sable (fora de `api`), que podem mudar entre versões.
- Hélices e partes animadas do Create não aparecem no LOD.
- Precisa estar no servidor e no cliente. Sem o mod no cliente, o servidor não envia os dados.
- A variante "cubic" do DH precisa de teste.
- A validação visual exige GPU (doc 04, camada 5). Aqui consigo testar a lógica e o tráfego de rede, mas o visual final precisa de alguém com placa de vídeo.

## Recomendação

Mod separado, pequeno (1 a 2 entregas), feito depois da Fase 2. Ele já beneficia as naves dos jogadores antes das civilizações existirem.
