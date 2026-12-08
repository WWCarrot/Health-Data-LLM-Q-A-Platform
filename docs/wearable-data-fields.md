# 手环导入字段说明

CSV 和 JSON 使用相同的标准字段，每行代表一个日期的每日汇总。日期必填，此外至少需要一个健康指标。未提供的指标可以留空或省略；未知单位需要先核对，导入器不会猜测或自动换算厂商单位。

| 字段 | 类型 / 单位 | 说明 |
| --- | --- | --- |
| `recordDate` | `yyyy-MM-dd` | 必填，每日汇总日期 |
| `sleepHours` | 小时，数字 | 总睡眠时长，例如 `7.5` |
| `deepSleepHours` | 小时，数字 | 深睡时长 |
| `lightSleepHours` | 小时，数字 | 浅睡时长 |
| `remSleepHours` | 小时，数字 | REM/快速眼动时长 |
| `awakeMinutes` | 分钟，整数 | 清醒总时长 |
| `awakeCount` | 次数，整数 | 清醒次数 |
| `sleepScore` | `0-100` 分，整数 | 设备提供的睡眠评分；演示记录使用模拟评分；页面圆环直接展示该字段 |
| `restingHeartRate` | bpm，整数 | 静息心率 |
| `averageHeartRate` | bpm，整数 | 平均心率 |
| `maximumHeartRate` | bpm，整数 | 最高心率 |
| `steps` | 步数，整数 | 当日步数 |
| `activeMinutes` | 分钟，整数 | 设备每日活动分钟，独立于手动记录的 `exerciseMinutes` |
| `caloriesKcal` | kcal，数字 | 活动热量或设备汇总热量 |
| `sourceDevice` | 文本 | 可选，设备名称 |
| `sourceRecordId` | 文本 | 可选，设备原始记录编号 |
| `timezone` | 时区文本 | 可选，建议使用 IANA 时区，例如 `Asia/Shanghai`；省略时使用后端系统时区，当前代码未验证所填名称 |

## 当前校验范围

| 字段 | 导入器实际限制 |
| --- | --- |
| 各睡眠小时数、`awakeMinutes`、`awakeCount` | 非负；当前没有校验睡眠阶段之和或睡眠时长上限 |
| `sleepScore` | 0～100 |
| 各心率字段 | 20～250 bpm |
| `steps` | 0～1,000,000 |
| `activeMinutes` | 0～1,440 分钟 |
| `caloriesKcal` | 0～20,000 kcal |

标为整数的字段不能填写 `30.5`；数字不能包含单位，例如应填写 `7.5`，而不是 `7.5小时`。缺失与零不同：留空表示未提供，`0` 表示真实记录为零。元数据字段（设备、时区等）不计入“至少一个健康指标”。

## 常用中文表头

| 标准字段 | 支持的中文别名 |
| --- | --- |
| `recordDate` / `sourceDevice` | 日期 / 设备 |
| `sleepHours` / `sleepScore` | 睡眠时长、睡眠小时 / 睡眠评分 |
| `deepSleepHours` / `lightSleepHours` / `remSleepHours` | 深睡、深睡时长 / 浅睡、浅睡时长 / 快速眼动 |
| `awakeMinutes` / `awakeCount` | 清醒分钟 / 清醒次数 |
| `restingHeartRate` / `averageHeartRate` / `maximumHeartRate` | 静息心率 / 平均心率 / 最高心率 |
| `steps` / `activeMinutes` / `caloriesKcal` | 步数 / 运动分钟 / 热量、卡路里 |

`运动分钟` 对应设备的 `activeMinutes`，不写入手动运动记录。完整别名以 [WearableImportService.createFieldAliases](../backend/src/main/java/com/healthmanager/service/WearableImportService.java) 为准。未知字段忽略并产生警告，CSV 中重复映射到同一标准字段的表头会导致整个文件被拒绝。

## 接收、更新与观察结果

接口为 `POST /api/wearable-data/import`，使用 `multipart/form-data`，文件字段名为 `file`。支持 UTF-8 CSV（包含 BOM）和 JSON 数组或 `{ "records": [] }`。文件限制为 10 MB、10,000 条记录；文件结构错误时不写入，单行校验错误时跳过该行。

同一天再次导入，会用新的有效记录更新整条手环记录，包括设备元数据。后一次未提供的指标会变为缺失值。例如先导入睡眠时长和步数，再仅导入步数，该日期原有睡眠时长会被清空。手动体重、运动强度与运动时长存于另一张表，不受手环记录更新影响。

同一文件内重复日期采用最后一条有效记录并产生警告；遇到已有 `PROVIDER_API` 记录则跳过文件记录。该来源为预留，项目当前不包含品牌云同步。

响应中的 `imported`、`updated` 按最终处理的日期统计，重复行可能只产生警告；不要用这些数量简单相加推断原始总行数。所有行无效时也可能返回 `200` 和错误列表，此时没有数据写入。文件名返回在响应中，数据库保存 SHA-256 摘要；应用不长期保存原始上传文件。

页面默认查询最近 14 天，可在顶部选择 7/14/30/90 天，后端看板支持 7～90 天且截至后端当天。模板可从导入区域下载，两个模板均包含一条同日期的 `LearningBand` 合成记录，不是真实设备数据；日期固定为 `2026-10-11`，体验时请改为练习当天或查询范围内的日期。依次导入两个模板时，第二次按同日更新，而不是新增第二条。已写入但范围外的日期不会显示；切换到包含该日期的范围后可在每日明细核对指标。完整示例、调试路线与验证边界见 [学习指南](learning-guide.md)。
