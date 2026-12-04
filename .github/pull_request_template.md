<!-- 文档与代码改动分开提交；Conventional Commits 英文 subject。见 CONTRIBUTING.md -->
<!-- Docs and code changes go in separate commits; Conventional Commits with English subjects. See CONTRIBUTING.md -->

## 变化 / Changes

<!-- 动机 + 行为变化（如无行为变化请注明） -->
<!-- Motivation + behaviour changes (say so explicitly if there are none) -->

## 关联 / Related

<!-- 关联 issue（如有）/ Related issue, if any: # -->

## 自查 / Checklist

- [ ] `./gradlew test` 本地全绿 / green locally
- [ ] `graph/` 核心逻辑改动已配单元测试（或说明为何不需要）/ core `graph/` changes come with unit tests (or why not)
- [ ] 实机验证情况已注明（含多人/服务端验证，如涉及权威状态）/ in-game verification noted (including multiplayer/server checks where authoritative state is touched)
- [ ] `changelog/unreleased.md` 的 WIP 板块已补行 / `changelog/unreleased.md` gained its WIP row
- [ ] 新代码注释为中英双语（中文为主）/ new code comments are bilingual (Chinese first)
- [ ] 未使用 `git add -A`，无无关文件混入 / no `git add -A`, no unrelated files
