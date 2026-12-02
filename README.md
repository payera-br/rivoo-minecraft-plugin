# Rivoo para Minecraft

Plugin para servidores de **Minecraft** (Spigot, Paper, Purpur, Folia, do 1.8.8 ao mais novo) e proxies
(**Velocity**, **BungeeCord**) que vende VIP, ranks e kits dentro do jogo com a [Rivoo](https://rivoo.gg).
O jogador digita `/comprar`, paga com Pix (QR num mapa na mão), cartão ou boleto, e o plugin entrega assim que o
pagamento é aprovado (Pix e cartão na hora), executando os comandos que você cadastrou no painel. O dinheiro cai direto na sua conta.

## Instalação

1. Baixe o plugin: **[rivoo-minecraft.jar](https://github.com/payera-br/rivoo-minecraft-plugin/releases/latest/download/rivoo-minecraft.jar)**
   (versão mais recente; outras em [Releases](https://github.com/payera-br/rivoo-minecraft-plugin/releases)). É um
   jar só para todo servidor e proxy (`rivoo-minecraft-paper.jar` é o mesmo arquivo, com o nome antigo).
2. Coloque o `.jar` na pasta `plugins/` do servidor (ou do proxy) e reinicie.
3. O console mostra um código de 8 letras, por exemplo `K7QM-2XPA`.
4. No painel da Rivoo: **Entrega → Servidores → Conectar servidor** e cole o código. Se você estiver no jogo como OP, o
   código aparece também no chat.

Pronto: o console mostra `Loja conectada` e `/comprar` já lista os produtos (com sku) do painel. Não é
preciso editar `config.yml` nem reiniciar de novo.

**Vindo da 0.x?** A 1.0.0 fala com a API nova da Rivoo (`/v1/agent`). A chave antiga (`cpk_…`) não vale
mais: ao subir, o plugin avisa e mostra um código novo; pareie de novo (dá para escolher a conexão
existente no painel). `rivoo.api-key`, `rivoo.channel`, `delivery.mode` e `products` no `config.yml` são
ignorados.

### Onde roda

| Servidor | Versões | Java | O que o jogador vê |
|---|---|---|---|
| Paper, Purpur e forks | 1.21 ao mais novo | 21+ | mapa com o QR, barra do tempo, títulos, fogos, botões no chat |
| Folia | 1.21 ao mais novo | 21+ | o mesmo do Paper (agendadores por região) |
| Spigot, Paper e forks antigos | 1.8.8 a 1.20.6 (Spigot: até o mais novo) | 8+ | mapa com o QR, títulos, botões no chat |
| Velocity | 3.3 ou mais novo (inclui o 4.x) | 17+ (o 4.x pede 25) | Pix no chat (copiar e checkout) |
| BungeeCord, Waterfall | atuais (jogadores 1.8 ao mais novo) | o que o BungeeCord pede (11+ no Waterfall 1.21) | Pix no chat (copiar e checkout) |

Uma entrada em Java 8 escolhe a implementação ao ligar: o Paper novo usa a completa (módulo `paper`); o resto usa
a compatível (módulo `bukkit`), que só usa o que a versão tem (o botão "Copiar Pix" exige o jogo 1.15+). O jar
também tem `bungee.yml` e `velocity-plugin.json`.

**Rede com proxy:** instale nos servidores onde comandos de item, kit e dinheiro rodam, e no proxy para comandos que
valem para a rede toda (por exemplo o LuckPerms do proxy: `lpv` no Velocity, `lpb` no BungeeCord). Cada um é pareado e vira um servidor no painel; no
proxy, "online" é estar em qualquer servidor da rede e o espaço no inventário não segura a entrega.

### Comandos

| Comando | Quem | O que faz |
|---|---|---|
| `/comprar [pacote]` | jogador | Abre o menu da loja (baú com os pacotes) ou gera o Pix de um deles |
| `/rivoo status` | admin | Servidor conectado, catálogo e Pix abertos |
| `rivoo connect` (ou `conectar`) | console | Gera um novo código de pareamento |
| `rivoo secret <chave>` | console | Conecta com uma chave `rck_…` gerada no painel ("Conectar com chave"), em vez do código |

### Como funciona

1. `/comprar vip` cria o pedido na Rivoo (`POST /v1/agent/orders`). Preço, regras e descontos vêm sempre
   do painel, nunca do servidor.
2. O jogador recebe o "Pergaminho de Pix": um mapa com o QR que só ele vê e que não sai do inventário, mais
   `[Copiar Pix]` e `[Abrir checkout]` no chat. Se a loja não estiver recebendo Pix agora (a Stripe dela sem Pix
   ativo), o jogador recebe `[Pagar no site]`: paga no checkout com o que a loja aceita (cartão) e o item chega pela
   mesma fila.
3. Pagou: o mapa some e o plugin executa os comandos que a Rivoo coloca na fila do servidor (inclusive os
   de compras feitas na loja web), em cerca de 1 s. Quem compra pelo site e entra depois recebe ao entrar: a
   fila é consultada de novo assim que um jogador entra. A cada consulta o plugin diz quem está online e com quantos espaços
   livres, e a Rivoo só devolve o que dá para executar agora: comando esperando jogador offline ou
   inventário cheio não segura os outros.
4. Cada comando volta para a Rivoo como ok ou falhou, com o que o servidor respondeu (o painel mostra a
   resposta no pedido). Falha é comando desconhecido, exceção, erro em vermelho de um comando do Minecraft
   ou uma resposta de plugin que é claramente erro ("Error: Player not found.", "Usage: …", "não encontrado").
   Falhou: o pedido mostra "Entrega falhou" com o motivo e o painel tenta de novo só nesse servidor. Plugin
   que responde depois, em outra thread (o LuckPerms), também é lido: o ack espera a resposta dele (até 4 s);
   num mesmo lote, o próximo comando desse plugin roda na consulta seguinte, para cada resposta ter dono.
5. Reiniciar o servidor não perde nada: Pix abertos e o QR do mapa continuam valendo, a fila fica na Rivoo
   e os resultados ainda sem ack ficam em `plugins/Rivoo/acks.json` (um comando não roda duas vezes).
6. Chave revogada ou servidor reconectado no painel: o plugin mostra um código de pareamento novo sozinho.

### Opções do comando (painel)

- **Esperar o jogador online**: o comando fica na fila até o jogador entrar.
- **Espaços livres no inventário**: o comando espera o jogador ter N espaços livres no inventário
  principal e avisa no chat ("Libere N espaços…", no máximo a cada 5 minutos).
- **Ícone** do produto: um item do Minecraft (ex.: `diamond_sword`) vira o ícone no menu do `/comprar`;
  sem um item válido, papel.
- **Atraso** e **Repetir**: a Rivoo só põe o comando na fila quando ele vence e agenda a próxima repetição
  depois que o plugin confirma a anterior; nada muda no plugin.

## Desenvolvimento

```
core/      Java 8 puro (sem Bukkit): protocolo do agente da Rivoo (/v1/agent), Pix abertos, fila de comandos,
           pareamento, e a montagem dos proxies (core/proxy)
bukkit/    entrada do plugin (Java 8) e a implementação compatível: Spigot/Paper 1.8.8+, API do 1.8.8 + reflexão
paper/     a implementação do Paper 1.20.5+ e do Folia (Java 21): mapa com QR, HUD, eventos
velocity/  Velocity (Java 17)
bungee/    BungeeCord/Waterfall (Java 8)
dist/      o jar único (rivoo-minecraft-<versão>.jar) com plugin.yml, bungee.yml e velocity-plugin.json
```

Todo o fluxo de dinheiro vive no `core`; o `paper` só mostra e executa comandos.

- `./gradlew build`: compila e roda os testes
- `./gradlew :dist:build`: o jar em `dist/build/libs/`
- Release: automática pelo release-please. Commits em Conventional Commits (`feat:`, `fix:`)
  mantêm aberto um PR de release com a próxima versão e o `CHANGELOG.md`; o merge dele publica
  a tag e o jar nas Releases. Não edite a versão nem crie tags à mão.

### Ambiente local

Pré-requisito: Docker com Compose e a API da Rivoo (`rivoo-api`) rodando na máquina, por padrão em
`localhost:4100` (outra URL: `RIVOO_API_URL=http://host.docker.internal:<porta> ./dev/up.sh`).

```bash
./dev/up.sh     # compila, instala o plugin e sobe tudo
```

Sobe um Paper 1.21.4 em `localhost:25565` (offline mode, pacífico) e o
[minecraft-web-client](https://github.com/zardoy/minecraft-web-client) em `http://localhost:8080`, com um patch
(`web-client/HeldMapUi.tsx`) que desenha o mapa na mão. O `up.sh` imprime o link para jogar pelo navegador.

O console (`docker compose logs -f minecraft`) mostra o código de pareamento; use-o no painel local. A API
não tem modo teste: com `PAYMENTS_FAKE_PIX=true` na `rivoo-api`, pague o Pix de `/comprar vip` com
`npm run dev:pay -- <paymentId>` (o id `pay_…` está no código Pix copia e cola). `./dev/down.sh` para;
`rm -rf server` recomeça do zero.

## Licença

[GPL-3.0](LICENSE)
