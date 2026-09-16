import axios from 'axios'

const client = axios.create({ baseURL: '/api' })

export function getDashboard(days = 14) {
  return client.get('/dashboard', { params: { days } }).then(({ data }) => data)
}

export function saveHealthLog(payload) {
  return client.post('/health-logs', payload)
}

export function regenerateWearableData(days = 14) {
  return client.post('/wearable-data/regenerate', null, { params: { days } })
}

export function consultAi(payload) {
  return client.post('/ai/consult', payload).then(({ data }) => data)
}

export function importWearableData(file, onUploadProgress) {
  const formData = new FormData()
  formData.append('file', file)
  return client.post('/wearable-data/import', formData, {
    headers: { 'Content-Type': 'multipart/form-data' },
    onUploadProgress
  }).then(({ data }) => data)
}
