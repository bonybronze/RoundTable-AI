# Workspace Rules

## Git Commit Workflow

- **每次改动都要 Commit**：每当完成一次代码、配置或文档改动，并在验证（编译/单测或相关检查）通过后，主动使用 `git add` 与 `git commit` 将本次改动提交到本地仓库，不要积攒多次改动后才提交。
- **Commit 规范**：沿用仓库现有的 Conventional Commits 风格（如 `feat(scope): ...`、`fix(scope): ...`、`docs: ...`），保持英文前缀，用简洁明确的中文描述改动内容。
- **边界约束**：
  - 提交前用 `git status --short` 确认只包含本次任务相关的文件，绝不提交密钥或本地构建产物（如 `key.kt`、`local.properties`、`*.apk` 等）。
  - 除非用户明确要求，否则只做本地 `commit`，不要擅自 `git push` 或 `--amend` 已有提交。
