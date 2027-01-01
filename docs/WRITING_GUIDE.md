# Writing for people and agents · 写作指南

本指南适用于所有贡献者和自动化助手编写或修改的 README、帮助、界面、报错、文档、注释、提交说明和交付记录。借鉴简化技术英语（STE）的清晰表达原则。项目没有声明 ASD-STE100 认证，也不使用英语词数或词表机械检查中文。按改动范围维护原文，保留产品语气。

- 一个概念使用一个名称。区分「退款」「撤销」「删除」以及「转出金额」「到账金额」。
- 先写条件，再写动作和可观察的结果。需要用户操作时直接说明谁做什么。
- 一句话聚焦一件事。避免容易误解的代词。涉及金额时写清币种和单位。
- 错误信息应说明影响和可行的恢复操作。只有在事务已回滚时才能写「未保存」。
- 保留命令、字段和 API 标识符的原文。不要把隐私、兼容性、性能或安全目标写成已验证事实。
- 更新公开材料前删除真实姓名、银行信息、收据、设备路径和授权链接。

|情境|推荐写法|
|---|---|
|跨币转账|转入账户使用 MYR。请填写实际到账的 MYR 金额。|
|导出|备份包含原图和备注。请保存到私有目录。|
|重复导入|新增 0 条，跳过 2 条已有记录。|

In English, name the actor and the object. Put prerequisites before commands. Use the same term for the same action across the UI, docs and tests. State what was measured, where it ran and what remains unknown. Preserve natural phrasing in each language.
