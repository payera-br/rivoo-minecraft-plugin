# rivoo-minecraft-plugin

Plugin Paper de entrega da Rivoo.

## Versionamento

- Commits e títulos de PR em Conventional Commits (`feat:`, `fix:`, `feat!:` para quebra).
  O tipo decide a próxima versão: `fix` → patch, `feat` → minor, `!` → major.
- **Nunca** edite a versão no `build.gradle.kts`, o `CHANGELOG.md` ou crie tags à mão.
- O release-please mantém aberto um PR "chore(main): release X.Y.Z". O merge dele cria a tag,
  a release no GitHub e anexa o jar (`releases/latest/download/rivoo-minecraft-paper.jar`,
  que o painel baixa).
