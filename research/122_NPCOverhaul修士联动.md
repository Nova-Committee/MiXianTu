# NPCOverhaul 修士联动

NPCOverhaul 负责 actor 的生成、外观、通用行为和交互。数据包通过 Saturn action `mxt:initialize_npc_profile` 给已加入世界的 actor 绑定修士档案。MiXianTu 复用原有的档案筛选、加权抽取、修士属性设定、修炼结算和受伤反击逻辑。原有修士的巡逻、打坐日程仍属于自有实体的调度。NPCOverhaul 的行为任务接入修士打坐与突破另行处理。

联动适配器用 NPCOverhaul 的 `InstanceExtensions` 保存身份、修炼、功法和 Saturn 资源及技能。每份状态复用已有附件 Codec。活体继续使用原附件作为运行状态，重建时由实例扩展恢复。Jade 沿用同一份档案和境界信息。

NPCOverhaul 通过本地 Maven 供编译使用。开发环境添加 `-PmxtWithNpco` 可在运行任务中加载联动模组。`mxt_test:cultivator_probe` 使用账本模式，验证初始化和实体重建后恢复进度、灵根、功法与已抽修行方向。

## JSON 联动

测试 actor 改由 `initial_samples` 抽取身份与修行方向，`on_initialize` 通过通用 action 授予灵根并学习功法。行为任务进入时尝试开始修炼，退出时停止修炼，并在驻留期间定期尝试突破。账本通过 `persistent_attachments` 保存真实的修炼状态。Jade 的身份与方向由 actor 模板展示，境界由 MiXianTu 直接读取修炼附件。

测试 actor 不再创建旧修士档案附件。旧实体与旧账本扩展的迁移仍待处理，原文描述的绑定路径用于现有数据包。两模组联动探针需要实跑确认，关注 `npco_cultivation_progress OK`。

## 移除旧修士运行时

MiXianTu 主代码不再依赖 NPCOverhaul。修士的实体、外观、命令、行为与账本由 NPCOverhaul 管理。MiXianTu 保留通用实体修炼结算与 Jade 境界投影。每个维度在结算前共同分配玩家、正在修炼且处于实体 tick 区域的其他活体和阵法的灵气份额。NPCOverhaul 的 Maven 依赖仅用于联动探针开发。

旧修士实体、档案和旧账本扩展没有自动迁移。联动探针使用新的 actor 与行为 JSON 验证账本附件恢复。
