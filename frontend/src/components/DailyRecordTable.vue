<script setup>
import { displayValue, intensityLabel, recordSourceLabel } from '../utils/healthDisplay'

defineProps({
  records: { type: Array, default: () => [] },
  selectedDate: { type: String, default: '' },
  days: { type: Number, default: 14 }
})
const emit = defineEmits(['select'])
const columns = [
  { field: 'sourceDevice', label: '设备', width: 130 },
  { field: 'sleepHours', label: '睡眠（小时）' },
  { field: 'sleepScore', label: '睡眠评分（分）' },
  { field: 'deepSleepHours', label: '深睡（小时）' },
  { field: 'lightSleepHours', label: '浅睡（小时）' },
  { field: 'remSleepHours', label: '快速眼动（小时）', width: 150 },
  { field: 'awakeMinutes', label: '清醒（分钟）' },
  { field: 'awakeCount', label: '清醒（次数）' },
  { field: 'restingHeartRate', label: '静息心率（bpm）', width: 150 },
  { field: 'averageHeartRate', label: '平均心率（bpm）', width: 150 },
  { field: 'maximumHeartRate', label: '最高心率（bpm）', width: 150 },
  { field: 'steps', label: '步数' },
  { field: 'activeMinutes', label: '设备活动（分钟）', width: 155 },
  { field: 'caloriesKcal', label: '设备热量（kcal）', width: 155 },
  { field: 'weightKg', label: '手动体重（kg）', width: 140 },
  { field: 'exerciseIntensity', label: '手动运动强度', width: 150 },
  { field: 'exerciseMinutes', label: '手动运动（分钟）', width: 155 }
]

function cellValue(row, field) {
  if (field === 'exerciseIntensity') {
    return row[field] == null ? '--' : `${intensityLabel(row[field])}（${row[field]}/5）`
  }
  return displayValue(row[field])
}
</script>

<template>
  <section class="entry-panel daily-records-panel" aria-label="每日数据明细">
    <div class="section-heading">
      <div>
        <p class="eyebrow">核对导入与手动记录</p>
        <h2>每日数据明细</h2>
      </div>
      <span class="section-context">最近 {{ days }} 天 · {{ records.length }} 个有记录的日期</span>
    </div>
    <p class="panel-description">横向滚动查看全部指标；点击一行切换睡眠详情。-- 表示未提供，0 表示记录为零。设备活动与手动运动分别显示。</p>
    <el-table
      :data="records"
      row-key="recordDate"
      :current-row-key="selectedDate"
      highlight-current-row
      border
      :max-height="420"
      empty-text="当前范围暂无记录，可录入或导入范围内的数据"
      @row-click="(row) => emit('select', row.recordDate)"
    >
      <el-table-column prop="recordDate" label="记录日期" width="125" fixed="left" />
      <el-table-column label="手环来源" width="135">
        <template #default="{ row }">{{ recordSourceLabel(row) }}</template>
      </el-table-column>
      <el-table-column
        v-for="column in columns"
        :key="column.field"
        :prop="column.field"
        :label="column.label"
        :min-width="column.width || 125"
        show-overflow-tooltip
      >
        <template #default="{ row }">{{ cellValue(row, column.field) }}</template>
      </el-table-column>
    </el-table>
  </section>
</template>
