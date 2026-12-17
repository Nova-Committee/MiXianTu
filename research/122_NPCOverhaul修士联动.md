# NPCOverhaul 修士联动

NPCOverhaul 负责 actor 的生成、外观、通用行为和交互。数据包通过 Saturn action `mxt:initialize_npc_profile` 给已加入世界的 actor 绑定修士档案。MiXianTu 复用原有的档案筛选、加权抽取、修士属性设定、修炼结算和受伤反击逻辑。原有修士的巡逻、打坐日程仍属于自有实体的调度。NPCOverhaul 的行为任务接入修士打坐与突破另行处理。

联动适配器用 NPCOverhaul 的 `InstanceExtensions` 保存身份、修炼、功法和 Saturn 资源及技能。每份状态复用已有附件 Codec。活体继续使用原附件作为运行状态，重建时由实例扩展恢复。Jade 沿用同一份档案和境界信息。

NPCOverhaul 通过本地 Maven 供编译使用。开发环境添加 `-PmxtWithNpco` 可在运行任务中加载联动模组。`mxt_test:cultivator_probe` 使用账本模式，验证初始化和实体重建后恢复进度、灵根、功法与已抽修行方向。
