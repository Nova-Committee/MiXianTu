# PlayerRevive 救援联动

PlayerRevive 管理倒地与复活结算。MXT 以可选编译依赖接入，通过实体条件 `mxt:player_downed` 查询服务端目标，动作 `mxt:revive_player` 调用 PlayerRevive 的复活入口。数据包可组合这两个类型，未安装联动模组时条件失败、动作无效果。

丹药绑定可用 `feed_downed` 启用主手右键喂丹。服务器检查倒地状态、交互距离、阵法保护和 PlayerRevive 的队友限制，然后以被喂玩家检查品级与药效条件、使用次数和冷却。成交从救援者手中扣一颗，保留原版容器剩余物处理，并以被喂玩家结算药效、丹毒和绑定使用记录。复活由丹药动作决定。

加载 PlayerRevive 与 CreativeCore 的专项 GameTest 两项通过，覆盖倒地检测、复活动作、一次喂丹救起目标，以及再次倒地时冷却拒绝。喂丹探针直接调用实体交互处理器。
