# 洛星遥动作库 / StarryNight motions

[独立动作编辑器](../../../tools/starry-night-editor/README.md)在这里保存可编辑的 24 fps 动作。每个关键帧内含姿势副本，删除来源姿势不影响动作。动作沿用角色的 [ARR 声明](../LICENSE)。

The [desktop editor](../../../tools/starry-night-editor/README.md) stores editable 24 fps motions here. Keys embed pose snapshots so a motion survives deletion of its source poses. The character’s [ARR notice](../LICENSE) applies to these animations.

两个示例都在第 0、12、19、28、48 帧依次安排倾听、抬头、点头、回弹与归位。 / Both examples listen, lift, nod, rebound and settle at frames 0, 12, 19, 28 and 48.

- [轻点头回应 / Gentle nod](gentle-response.json)（`"version": 1`）各部位共用整段时间。 / All parts use the full segment.
- [轻点头回应 · 自然跟随 / Gentle nod · Natural follow](gentle-response-timed.json)（`"version": 2`）在相同姿势间错开各部位的动作。 / The same key poses use staggered timing between keys.

含自定义时序的动作保存为版本 2。每段左端键可用 `"timing": {"GAZE":[0,45],"HEAD":[12,88]}` 指定开始和到位百分比。此例中，视线在本段的 45% 处到位，头颈从 12% 动到 88%。未指定的部位沿用整段时间。末键没有后续区段，省略 `timing`。

The editor saves motions with custom timing as version 2. Each segment’s left key can include a `timing` object with start and end percentages. In the example above, the eyes finish at 45% while the head and neck move from 12% to 88%. Unlisted parts use the full segment. Omit `timing` on the final key.
