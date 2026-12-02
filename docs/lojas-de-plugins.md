# Modrinth e Hangar

Os painéis de hospedagem de Minecraft têm um instalador de plugins de um clique que puxa do Modrinth e do
Hangar. Com a Rivoo lá, o dono do servidor busca "Rivoo", clica em Instalar e reinicia: não baixa nem envia
arquivo nenhum. Cada release publica o mesmo jar nas duas lojas (`.github/workflows/stores.yml`).

## Configurar (uma vez)

1. **Modrinth**: crie o projeto `rivoo` (tipo Plugin) em modrinth.com, com o texto abaixo, licença do repositório
   e o link do código. Gere um token em *Settings → PATs* com `Read projects`, `Create versions` e `Read versions`.
2. **Hangar**: crie o projeto `Rivoo` em hangar.papermc.io (categoria *Economy*), com o texto abaixo. Gere uma
   chave em *Settings → API Keys* com `create_version`.
3. No GitHub do plugin, *Settings → Secrets and variables → Actions*:
   - segredos `MODRINTH_TOKEN` e `HANGAR_API_KEY`;
   - variáveis `MODRINTH_PROJECT` e `HANGAR_PROJECT` só se o slug for outro.
4. **SpigotMC** (manual, sem API de upload): crie o recurso em spigotmc.org com o mesmo texto e o link de download
   `https://github.com/payera-br/rivoo-minecraft-plugin/releases/latest/download/rivoo-minecraft.jar` (recurso
   externo). Como o link é sempre o da versão mais nova, só precisa atualizar o texto da versão quando quiser.
5. Publique a release atual: *Actions → Lojas de plugins → Run workflow*, tag `v1.5.0`. As próximas saem sozinhas.

Os projetos novos passam por uma revisão das lojas antes de aparecer na busca. O script nunca rodou de verdade: a
primeira execução manual (passo 5) é o teste; se falhar, o log do Actions mostra a resposta da loja.

## Texto da página

**Resumo:** Venda VIP, ranks e kits dentro do jogo, com entrega na hora. Sell ranks and kits in-game, delivered instantly.

**Descrição:**

> O jogador digita `/comprar`, escolhe no menu e paga com Pix (pelo QR que aparece num mapa na mão), cartão ou
> boleto. Aprovado o pagamento (Pix e cartão na hora), o plugin entrega rodando os comandos que você cadastrou no painel da
> [Rivoo](https://rivoo.gg), e o dinheiro cai direto na sua conta.
>
> **Instalar:** instale, reinicie e copie o código de 8 letras que aparece no console (ou no chat, se você for OP).
> No painel da Rivoo, em *Entrega → Servidores*, cole o código. Pronto.
>
> - Spigot, Paper, Purpur e Folia, do 1.8.8 ao mais novo; Velocity e BungeeCord.
> - Entrega só com o jogador online, com espaço no inventário, e reenvio pelo painel.
> - Um jar só para todo servidor.
>
> ---
>
> Players type `/comprar`, pick a package and pay with Pix (a QR code shown on an in-game map), card or boleto.
> Once the payment clears (Pix and card instantly), the plugin delivers by running the commands you set up in the [Rivoo](https://rivoo.gg)
> dashboard, and the money goes straight to your account.
> Install, restart, and paste the 8-letter code from the console into the dashboard.
