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

