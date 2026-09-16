# 手环导入字段说明

CSV 和 JSON 使用相同的标准字段。未提供的指标可以留空或省略，不要把未知单位的数据直接换算后导入。

| 字段 | 类型 / 单位 | 说明 |
| --- | --- | --- |
| `recordDate` | `yyyy-MM-dd` | 必填，每日汇总日期 |
| `sleepHours` | 小时，数字 | 总睡眠时长，例如 `7.5` |
| `deepSleepHours` | 小时，数字 | 深睡时长 |
| `lightSleepHours` | 小时，数字 | 浅睡时长 |
| `remSleepHours` | 小时，数字 | REM/快速眼动时长 |
| `awakeMinutes` | 分钟，整数 | 清醒总时长 |
| `awakeCount` | 次数，整数 | 清醒次数 |
| `sleepScore` | `0-100`，整数 | 设备提供的睡眠评分 |
| `restingHeartRate` | bpm，整数 | 静息心率 |
| `averageHeartRate` | bpm，整数 | 平均心率 |
| `maximumHeartRate` | bpm，整数 | 最高心率 |
| `steps` | 步数，整数 | 当日步数 |
| `activeMinutes` | 分钟，整数 | 活动/运动分钟数 |
| `caloriesKcal` | kcal，数字 | 活动热量或设备汇总热量 |
| `sourceDevice` | 文本 | 可选，设备名称 |
| `sourceRecordId` | 文本 | 可选，设备原始记录编号 |
| `timezone` | IANA 时区文本 | 可选，例如 `Asia/Shanghai` |

允许的数值范围、中文表头别名和导入规则见项目根目录的 `README.md`。
