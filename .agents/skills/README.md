# Vendored agent skills / 内置代理技能

Vendored from [mattpocock/skills](https://github.com/mattpocock/skills) @ `e4d08bb` (pinned 2026-12-04), **MIT** — see [LICENSE](LICENSE).

源自 mattpocock/skills（MIT 许可，见 LICENSE），钉在 `e4d08bb`。放这里是为了让仓库 `CLAUDE.md` 的「追问规则」在全新 clone 里也能解析到技能，而不是依赖某台机器的用户全局目录。

| Skill | Upstream path |
|-------|---------------|
| `grilling/` | `skills/productivity/grilling/` |
| `grill-me/` | `skills/productivity/grill-me/` |
| `grill-with-docs/` | `skills/engineering/grill-with-docs/` |
| `domain-modeling/` | `skills/engineering/domain-modeling/` |

**Update / 更新**：re-download those four directories from upstream `main`, replace in place, refresh the pin above. Keep the upstream layout (including `agents/openai.yaml`) so future diffs stay trivial. / 从上游 main 重新下载这四个目录原位替换、更新上方 pin；保持上游目录结构（含 `agents/openai.yaml`），后续对账 diff 零成本。
