<script setup>
import { computed, nextTick, onBeforeUnmount, onMounted, reactive, ref, watch } from 'vue'
import * as echarts from 'echarts'
import { Calendar, DataAnalysis, Refresh, TrendCharts, WarningFilled } from '@element-plus/icons-vue'
import { ElMessage } from 'element-plus'
import { getDashboard, regenerateWearableData, saveHealthLog } from './api'
import AiConsultantPanel from './components/AiConsultantPanel.vue'
import WearableImportPanel from './components/WearableImportPanel.vue'
import DailyRecordTable from './components/DailyRecordTable.vue'
import { sourceLabels, recordSourceLabel, intensityLabel, displayValue } from './utils/healthDisplay'

const dashboard = ref({ records: [], warning: null })
const loading = ref(false)
const saving = ref(false)
const regenerating = ref(false)
const days = ref(14)
const dashboardDays = ref(14)
const dashboardError = ref('')
const dayOptions = [7, 14, 30, 90]
let dashboardRequestId = 0
const trendChartRef = ref()
const detailChartRef = ref()
const ringChartRef = ref()
const chartInstances = []
const selectedRecordDate = ref('')
let ringChartInstance = null

const form = reactive({
  recordDate: new Date(),
  weightKg: 65,
  exerciseIntensity: 3,
  exerciseMinutes: 30
})

const latestRecord = computed(() => dashboard.value.records.at(-1) || null)
const selectedSleepRecord = computed(() => {
  return dashboard.value.records.find((item) => item.recordDate === selectedRecordDate.value) || latestRecord.value
})
const sleepAssessment = computed(() => {
  const score = selectedSleepRecord.value?.sleepScore
  if (score == null) {
    return { range: '暂无数据', level: '数据不足', tone: 'caution', advice: '当前日期没有睡眠评分，导入手环睡眠数据后可以获得更准确的恢复建议。' }
  }
  if (score < 50) {
    return { range: '0-49 分', level: '睡眠质量较差', tone: 'poor', advice: '优先减少训练负荷，安排充足睡眠；若持续多日偏低，建议关注身体恢复情况。' }
  }
  if (score < 60) {
    return { range: '50-59 分', level: '需要改善', tone: 'caution', advice: '建议降低当日运动强度，避免咖啡因摄入过晚，并尽量固定入睡时间。' }
  }
  if (score < 75) {
    return { range: '60-74 分', level: '恢复一般', tone: 'fair', advice: '可进行中低强度活动，今天优先补充水分并保证规律作息。' }
  }
  if (score < 90) {
    return { range: '75-89 分', level: '恢复良好', tone: 'good', advice: '身体恢复较稳定，可按计划运动，注意维持睡前放松习惯。' }
  }
  return { range: '90-100 分', level: '恢复优秀', tone: 'excellent', advice: '睡眠状态优秀，可保持当前作息节奏和适度训练安排。' }
})
const warningType = computed(() => {
  if (dashboard.value.warning?.level === 'HIGH') return 'error'
  if (dashboard.value.warning?.level === 'MEDIUM') return 'warning'
  if (dashboard.value.warning?.level === 'INFO') return 'info'
  return 'success'
})

const sourceLabel = computed(() => {
  const sources = new Set(dashboard.value.records.map((item) => item.dataSource).filter(Boolean))
  if (!sources.size) return '暂无手环数据'
  if (sources.size > 1) return '混合手环来源'
  return sourceLabels[[...sources][0]] || '未知手环来源'
})

const formatDate = (date) => {
  const parsed = typeof date === 'string' ? new Date(`${date}T00:00:00`) : date
  return `${parsed.getMonth() + 1}/${parsed.getDate()}`
}

const formatLongDate = (date) => date?.replaceAll('-', '.') ?? '--'

const toApiDate = (date) => {
  const year = date.getFullYear()
  const month = String(date.getMonth() + 1).padStart(2, '0')
  const day = String(date.getDate()).padStart(2, '0')
  return `${year}-${month}-${day}`
}

function disposeCharts() {
  chartInstances.splice(0).forEach((chart) => chart.dispose())
  ringChartInstance = null
}

function createRingOption() {
  const hasSleepScore = selectedSleepRecord.value?.sleepScore != null
  const sleepScore = hasSleepScore ? selectedSleepRecord.value.sleepScore : 0
  const remainingScore = 100 - sleepScore
  return {
    tooltip: {
      trigger: 'item',
      backgroundColor: '#20312e',
      borderWidth: 0,
      textStyle: { color: '#ffffff' },
      formatter: (params) => {
        if (!hasSleepScore) {
          return '暂无睡眠评分'
        }
        if (params.name === '睡眠评分') {
          return `睡眠评分<br/><strong>${sleepScore} 分</strong>`
        }
        return `距满分<br/><strong>${remainingScore} 分</strong>`
      }
    },
    title: [
      {
        text: hasSleepScore ? `${sleepScore}` : '--',
        left: 'center',
        top: '34%',
        textStyle: { color: '#20312e', fontSize: 30, fontWeight: 700 }
      },
      {
        text: '睡眠评分',
        left: 'center',
        top: '56%',
        textStyle: { color: '#71817d', fontSize: 12, fontWeight: 500 }
      }
    ],
    series: [{
      type: 'pie',
      radius: ['68%', '84%'],
      center: ['50%', '50%'],
      startAngle: 90,
      clockwise: false,
      cursor: 'pointer',
      animationDuration: 500,
      label: { show: false },
      emphasis: {
        scale: true,
        scaleSize: 12,
        itemStyle: {
          shadowBlur: 12,
          shadowColor: 'rgba(32, 49, 46, 0.22)'
        }
      },
      data: [
        { value: sleepScore, name: '睡眠评分', itemStyle: { color: '#268a7c', borderRadius: 8 } },
        { value: remainingScore, name: '距满分', itemStyle: { color: '#f5f7f6', borderColor: '#dce6e2', borderWidth: 1, borderRadius: 8 } }
      ]
    }]
  }
}

function updateRingChart() {
  ringChartInstance?.setOption(createRingOption(), true)
}

function initCharts() {
  disposeCharts()
  const records = dashboard.value.records
  if (!records.length || !trendChartRef.value || !detailChartRef.value || !ringChartRef.value) return

  const dates = records.map((item) => formatDate(item.recordDate))
  const trendChart = echarts.init(trendChartRef.value)
  trendChart.setOption({
    color: ['#268a7c', '#e56b4f', '#e6a23c'],
    tooltip: { trigger: 'axis', backgroundColor: '#1f2d2c', borderWidth: 0, textStyle: { color: '#ffffff' } },
    legend: { type: 'scroll', top: 8, left: 12, right: 12, itemWidth: 12, itemGap: 10, textStyle: { color: '#536460', fontSize: 11 } },
    grid: { left: 42, right: 92, top: 64, bottom: 32 },
    xAxis: { type: 'category', data: dates, boundaryGap: false, axisLine: { lineStyle: { color: '#d9e2df' } }, axisLabel: { color: '#70807c' } },
    yAxis: [
      { type: 'value', name: '睡眠(小时)', min: 0, max: 10, splitLine: { lineStyle: { color: '#edf1ef' } }, axisLabel: { color: '#70807c' }, nameTextStyle: { color: '#70807c' } },
      { type: 'value', name: '心率/强度', min: 0, max: 120, position: 'right', splitLine: { show: false }, axisLabel: { color: '#70807c' }, nameTextStyle: { color: '#70807c' } }
    ],
    series: [
      { name: '睡眠时长', type: 'line', yAxisIndex: 0, smooth: true, symbolSize: 7, data: records.map((item) => item.sleepHours), areaStyle: { color: 'rgba(38, 138, 124, 0.10)' }, lineStyle: { width: 3 } },
      {
        name: '平均心率', type: 'line', yAxisIndex: 1, smooth: true, symbolSize: 6,
        data: records.map((item) => item.averageHeartRate), lineStyle: { width: 2 },
        markLine: {
          symbol: ['none', 'none'],
          lineStyle: { type: 'dotted', color: '#e56b4f', width: 1.5 },
          label: { formatter: '心率均值: {c}', position: 'insideEndTop', color: '#c75b43', fontSize: 11 },
          data: [{ type: 'average', name: '心率均值' }]
        }
      },
      {
        name: '运动强度', type: 'line', yAxisIndex: 1, smooth: true, symbolSize: 6,
        data: records.map((item) => item.exerciseIntensity), lineStyle: { width: 2, type: 'dashed' },
        markLine: {
          symbol: ['none', 'none'],
          lineStyle: { type: 'dotted', color: '#d18f24', width: 1.5 },
          label: { formatter: '强度均值: {c}', position: 'insideEndBottom', color: '#a66e15', fontSize: 11 },
          data: [{ type: 'average', name: '强度均值' }]
        }
      }
    ]
  })

  const detailChart = echarts.init(detailChartRef.value)
  detailChart.setOption({
    color: ['#4b7bec', '#52b788', '#aa80e8', '#f4a261'],
    tooltip: { trigger: 'axis', axisPointer: { type: 'shadow' } },
    legend: { type: 'scroll', top: 8, left: 12, right: 12, itemWidth: 12, itemGap: 10, textStyle: { color: '#536460', fontSize: 11 } },
    grid: { left: 42, right: 42, top: 64, bottom: 32 },
    xAxis: { type: 'category', data: dates, axisLine: { lineStyle: { color: '#d9e2df' } }, axisLabel: { color: '#70807c' } },
    yAxis: { type: 'value', name: '小时', splitLine: { lineStyle: { color: '#edf1ef' } }, axisLabel: { color: '#70807c' }, nameTextStyle: { color: '#70807c' } },
    series: [
      { name: '深睡', type: 'bar', stack: 'sleep', barMaxWidth: 22, data: records.map((item) => item.deepSleepHours) },
      { name: '浅睡', type: 'bar', stack: 'sleep', barMaxWidth: 22, data: records.map((item) => item.lightSleepHours) },
      { name: '快速眼动', type: 'bar', stack: 'sleep', barMaxWidth: 22, data: records.map((item) => item.remSleepHours) },
      { name: '清醒', type: 'bar', stack: 'sleep', barMaxWidth: 22, data: records.map((item) => item.awakeMinutes == null ? null : item.awakeMinutes / 60) }
    ]
  })
  detailChart.on('click', (params) => {
    if (params.componentType === 'series' && typeof params.dataIndex === 'number') {
      selectedRecordDate.value = records[params.dataIndex].recordDate
    }
  })

  const ringChart = echarts.init(ringChartRef.value)
  ringChartInstance = ringChart
  ringChart.setOption(createRingOption())
  chartInstances.push(trendChart, detailChart, ringChart)
}

async function loadDashboard() {
  const requestId = ++dashboardRequestId
  const requestDays = days.value
  loading.value = true
  dashboardError.value = ''
  try {
    const response = await getDashboard(requestDays)
    if (requestId !== dashboardRequestId) return
    dashboard.value = response
    dashboardDays.value = requestDays
    if (!dashboard.value.records.some((item) => item.recordDate === selectedRecordDate.value)) {
      selectedRecordDate.value = dashboard.value.records.at(-1)?.recordDate ?? ''
    }
    await nextTick()
    if (requestId !== dashboardRequestId) return
    initCharts()
  } catch {
    if (requestId !== dashboardRequestId) return
    dashboardError.value = `查询未完成，当前仍展示最近 ${dashboardDays.value} 天的上次结果。请检查后端后重试。`
    ElMessage.error('无法连接后端服务，请确认服务已启动。')
  } finally {
    if (requestId === dashboardRequestId) loading.value = false
  }
}

async function submitLog() {
  saving.value = true
  try {
    await saveHealthLog({ ...form, recordDate: toApiDate(form.recordDate) })
    ElMessage.success('所选日期的手动记录已保存')
    await loadDashboard()
  } catch {
    ElMessage.error('保存失败，请检查录入内容。')
  } finally {
    saving.value = false
  }
}

async function regenerate() {
  regenerating.value = true
  try {
    await regenerateWearableData(dashboardDays.value)
    ElMessage.success('已刷新演示数据，保留文件导入与 API 来源记录')
    await loadDashboard()
  } catch {
    ElMessage.error('模拟数据生成失败。')
  } finally {
    regenerating.value = false
  }
}

function handleResize() {
  chartInstances.forEach((chart) => chart.resize())
}

watch(selectedRecordDate, () => updateRingChart())
watch(days, () => loadDashboard())

onMounted(() => {
  loadDashboard()
  window.addEventListener('resize', handleResize)
})

onBeforeUnmount(() => {
  window.removeEventListener('resize', handleResize)
  disposeCharts()
})
</script>

<template>
  <main class="app-shell">
    <header class="topbar">
      <div class="brand">
        <div class="brand-mark"><TrendCharts /></div>
        <div>
          <h1>health-manager</h1>
          <p>个人健康概览</p>
        </div>
      </div>
      <div class="topbar-actions">
        <span><Calendar /> 查询范围</span>
        <el-select v-model="days" class="range-select" aria-label="查询天数" :disabled="loading || regenerating">
          <el-option v-for="option in dayOptions" :key="option" :label="`最近 ${option} 天`" :value="option" />
        </el-select>
        <el-button :loading="regenerating" :disabled="loading || !!dashboardError" :icon="Refresh" plain @click="regenerate">刷新演示数据</el-button>
      </div>
    </header>

    <section v-loading="loading" class="content-wrap">
      <div v-if="dashboardError" class="dashboard-error">
        <el-alert :title="dashboardError" type="warning" :closable="false" show-icon />
        <el-button plain @click="loadDashboard">重试查询</el-button>
      </div>
      <section class="section-heading overview-heading" aria-label="概览说明">
        <div>
          <p class="eyebrow">健康总览</p>
          <h2>最近记录概览</h2>
        </div>
        <span class="section-context">记录日期 {{ formatLongDate(latestRecord?.recordDate) }} · {{ recordSourceLabel(latestRecord) }}</span>
      </section>
      <section class="overview" aria-label="最近记录概览">
        <article class="metric-card sleep">
          <div class="metric-card-top"><span class="metric-label">记录睡眠</span><span class="metric-symbol" aria-hidden="true">睡</span></div>
          <strong>{{ latestRecord?.sleepHours ?? '--' }}<small v-if="latestRecord?.sleepHours != null"> 小时</small></strong>
          <span class="metric-note">睡眠评分 {{ latestRecord?.sleepScore ?? '--' }} / 100 分</span>
        </article>
        <article class="metric-card heart">
          <div class="metric-card-top"><span class="metric-label">静息心率</span><span class="metric-symbol" aria-hidden="true">心</span></div>
          <strong>{{ latestRecord?.restingHeartRate ?? '--' }}<small v-if="latestRecord?.restingHeartRate != null"> bpm</small></strong>
          <span class="metric-note">平均 {{ latestRecord?.averageHeartRate ?? '--' }}<span v-if="latestRecord?.averageHeartRate != null"> bpm</span></span>
        </article>
        <article class="metric-card activity">
          <div class="metric-card-top"><span class="metric-label">手动运动</span><span class="metric-symbol" aria-hidden="true">动</span></div>
          <strong>{{ intensityLabel(latestRecord?.exerciseIntensity) }}</strong>
          <span class="metric-note">{{ latestRecord?.exerciseMinutes ?? '--' }}<span v-if="latestRecord?.exerciseMinutes != null"> 分钟</span></span>
        </article>
        <article class="metric-card weight">
          <div class="metric-card-top"><span class="metric-label">手动体重</span><span class="metric-symbol" aria-hidden="true">重</span></div>
          <strong>{{ latestRecord?.weightKg ?? '--' }}<small v-if="latestRecord?.weightKg != null"> kg</small></strong>
          <span class="metric-note">来自该日期的手动记录</span>
        </article>
      </section>

      <section class="entry-panel entry-strip">
        <div class="entry-strip-title">
          <p class="eyebrow">每日记录</p>
          <h2>按日期录入体重与运动</h2>
          <p class="entry-strip-note">保存手动记录后刷新看板与规则提醒</p>
        </div>
        <el-form class="quick-entry-form" label-position="top" @submit.prevent="submitLog">
          <el-form-item label="日期">
            <el-date-picker v-model="form.recordDate" type="date" value-format="" :clearable="false" />
          </el-form-item>
          <el-form-item label="体重">
            <div class="field-with-unit">
              <el-input-number v-model="form.weightKg" :min="25" :max="300" :precision="1" :step="0.1" controls-position="right" />
              <span class="form-unit">kg</span>
            </div>
          </el-form-item>
          <el-form-item label="手动运动强度">
            <div class="intensity-field">
              <div class="intensity-slider">
                <el-slider v-model="form.exerciseIntensity" :min="1" :max="5" :step="1" show-stops />
                <div class="intensity-scale" aria-hidden="true"><span>轻松</span><span>适中</span><span>极高</span></div>
              </div>
              <div class="intensity-readout">当前：{{ intensityLabel(form.exerciseIntensity) }} · {{ form.exerciseIntensity }} / 5</div>
            </div>
          </el-form-item>
          <el-form-item label="手动运动时长">
            <div class="field-with-unit">
              <el-input-number v-model="form.exerciseMinutes" :min="0" :max="600" :step="5" controls-position="right" />
              <span class="form-unit">分钟</span>
            </div>
          </el-form-item>
          <el-button type="primary" native-type="submit" :loading="saving" class="save-button">保存记录</el-button>
        </el-form>
      </section>

      <section class="workspace">
        <section class="charts-area">
          <div class="section-heading">
            <div>
              <p class="eyebrow">身体负荷</p>
              <h2>睡眠、心率与运动趋势</h2>
            </div>
            <span class="data-source"><DataAnalysis /> {{ sourceLabel }}</span>
          </div>
          <div ref="trendChartRef" class="chart chart-primary"></div>

          <div class="section-heading compact-heading">
            <div>
              <p class="eyebrow">细节追踪</p>
              <h2>睡眠阶段与清醒时长</h2>
            </div>
          </div>
          <div ref="detailChartRef" class="chart chart-secondary"></div>

          <div class="sleep-date-picker" aria-label="选择睡眠记录日期">
            <button
              v-for="record in dashboard.records"
              :key="record.recordDate"
              type="button"
              class="sleep-date-choice"
              :class="{ active: selectedRecordDate === record.recordDate }"
              @click="selectedRecordDate = record.recordDate"
            >
              {{ formatDate(record.recordDate) }}
            </button>
          </div>

          <section v-if="selectedSleepRecord" class="sleep-score-summary">
            <div class="selected-score" :class="sleepAssessment.tone">
              <p class="eyebrow">{{ formatLongDate(selectedSleepRecord.recordDate) }} 睡眠评分</p>
              <div><strong>{{ selectedSleepRecord.sleepScore ?? '--' }}</strong><span v-if="selectedSleepRecord.sleepScore != null">/ 100 分</span></div>
              <p class="score-state">{{ sleepAssessment.level }}</p>
            </div>
            <dl class="sleep-stage-list">
              <div><dt><i class="stage-dot deep"></i>深睡</dt><dd>{{ displayValue(selectedSleepRecord.deepSleepHours, ' 小时') }}</dd></div>
              <div><dt><i class="stage-dot light"></i>浅睡</dt><dd>{{ displayValue(selectedSleepRecord.lightSleepHours, ' 小时') }}</dd></div>
              <div><dt><i class="stage-dot rem"></i>快速眼动</dt><dd>{{ displayValue(selectedSleepRecord.remSleepHours, ' 小时') }}</dd></div>
              <div><dt><i class="stage-dot awake"></i>清醒</dt><dd>{{ displayValue(selectedSleepRecord.awakeCount, ' 次') }} · {{ displayValue(selectedSleepRecord.awakeMinutes, ' 分钟') }}</dd></div>
            </dl>
            <p class="sleep-advice">{{ sleepAssessment.advice }}</p>
          </section>

          <section class="sleep-score-guide">
            <div class="section-heading">
              <div>
                <p class="eyebrow">应用参考说明</p>
                <h2>睡眠评分分段参考</h2>
              </div>
              <span class="score-guide-note">当前：{{ sleepAssessment.range }}</span>
            </div>
            <p class="panel-description">评分来自设备或演示数据；以下分段为应用参考说明。</p>
            <div class="score-rule-list">
              <div class="score-rule poor"><strong>0-49</strong><span>优先恢复</span></div>
              <div class="score-rule caution"><strong>50-59</strong><span>需要改善</span></div>
              <div class="score-rule fair"><strong>60-74</strong><span>恢复一般</span></div>
              <div class="score-rule good"><strong>75-89</strong><span>恢复良好</span></div>
              <div class="score-rule excellent"><strong>90-100</strong><span>恢复优秀</span></div>
            </div>
          </section>
        </section>

        <aside class="side-panel">
          <section class="ring-panel">
            <div class="panel-title">
              <div>
                <p class="eyebrow">{{ formatLongDate(selectedSleepRecord?.recordDate) }} 状态</p>
                <h2>睡眠评分</h2>
              </div>
              <span class="ring-score-label">/ 100 分</span>
            </div>
            <div ref="ringChartRef" class="ring-chart"></div>
            <div class="ring-meta">
              <span>来源 {{ recordSourceLabel(selectedSleepRecord) }}</span>
              <span>睡眠 {{ displayValue(selectedSleepRecord?.sleepHours, ' 小时') }}</span>
              <span>清醒 {{ displayValue(selectedSleepRecord?.awakeCount, ' 次') }} / {{ displayValue(selectedSleepRecord?.awakeMinutes, ' 分钟') }}</span>
              <span>静息 {{ displayValue(selectedSleepRecord?.restingHeartRate, ' bpm') }}</span>
              <span>设备活动 {{ displayValue(selectedSleepRecord?.activeMinutes, ' 分钟') }}</span>
            </div>
          </section>

          <section class="warning-panel" :class="`warning-${dashboard.warning?.level?.toLowerCase()}`">
            <div class="warning-icon"><WarningFilled /></div>
            <div>
              <p class="eyebrow">规则提醒</p>
              <h2>{{ dashboard.warning?.title ?? '正在分析' }}</h2>
            </div>
            <el-alert v-if="dashboard.warning" :title="dashboard.warning.message" :type="warningType" :closable="false" show-icon />
            <p v-if="dashboard.warning" class="suggestion">{{ dashboard.warning.suggestion }}</p>
            <p class="panel-description">依据最近 {{ dashboardDays }} 天记录生成，具体日期见提醒内容。</p>
          </section>
        </aside>
      </section>

      <DailyRecordTable
        :records="dashboard.records"
        :selected-date="selectedRecordDate"
        :days="dashboardDays"
        @select="selectedRecordDate = $event"
      />

      <section class="tools-section" aria-label="智能与数据工具">
        <div class="section-heading tools-heading">
          <div>
            <p class="eyebrow">智能与数据</p>
            <h2>让健康记录更有价值</h2>
          </div>
          <span class="section-context">AI 不保存问答历史 · 导入后不长期保存原始文件</span>
        </div>
        <div class="tools-grid">
          <AiConsultantPanel :days="dashboardDays" :disabled="loading || !!dashboardError || days !== dashboardDays" />
          <WearableImportPanel :days="dashboardDays" @imported="loadDashboard" />
        </div>
      </section>
    </section>
  </main>
</template>
