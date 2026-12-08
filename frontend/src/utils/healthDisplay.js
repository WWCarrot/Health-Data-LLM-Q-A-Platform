export const sourceLabels = {
  PROVIDER_API: 'API 来源数据',
  FILE_IMPORT: '文件导入数据',
  SIMULATED: '演示数据'
}

export function recordSourceLabel(record) {
  if (!record) return '暂无记录'
  if (!record.dataSource) return '仅手动记录'
  return sourceLabels[record.dataSource] || '未知手环来源'
}

export function intensityLabel(value) {
  const labels = ['', '轻松', '轻度', '适中', '高强度', '极高']
  return value ? labels[value] : '未录入'
}

export const displayValue = (value, suffix = '') => value == null ? '--' : `${value}${suffix}`
