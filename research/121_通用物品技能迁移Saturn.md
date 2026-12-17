# 通用物品技能迁移 Saturn

法器定义和物品组件都能为一堆物品授予技能。组件也适合普通物品，因此由 Saturn 注册 `saturn:item_abilities`、`saturn:storage` 和 `saturn:add_ability`，供两个 Minecraft 分支共用。MiXianTu 通过技能钩子提供法器定义上的技能，并继续处理归属、储物容量和共享库存。

Saturn 在装备和轮盘入口合并组件技能与各模组的钩子结果，按技能去重。MiXianTu 的法器详情和储物规则读取该法器定义与物品组件的并集。物品状态继续按技能 ID 和状态种类寻址。

旧组件 `mxt:item_abilities` 和 `mxt:storage` 通过 NeoForge 注册表别名落到同一组件实例。旧堆叠能直接加载，重新保存时使用 `saturn:*` ID。旧动作 `mxt:add_ability` 由既有的 Saturn 别名机制解析。两类组件的负载格式沿用原样。

物品条件 `saturn:item_abilities` 通过同一技能钩子检查物品堆，保留技能 ID 与标签匹配。实体条件 `saturn:has_equipped_item` 保留原版槽位名以及原有的 `slots` 数组格式。全部额外装备和按命名空间查槽位分别由技能钩子提供，MiXianTu 将 `curios:<槽位>` 接到 Curios。两个旧条件 ID 由既有的 Saturn 别名机制解析。

两个 Saturn 分支的框架检查都覆盖了别名解码与规范 ID 编码。MiXianTu 补充了旧物品堆反序列化和旧动作授予的探针，已编译，待实机执行。
