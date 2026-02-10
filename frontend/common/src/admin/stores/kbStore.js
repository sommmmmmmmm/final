import { reactive } from 'vue'

const VITE_API_BASE_URL = 'http://localhost:8080'

const state = reactive({
  kbData: null,
  kbVersions: [],
  selectedKbVersion: null,
  kbStatus: { message: '', type: '' },
  kbChatMessages: [
    { role: 'system', content: 'KB 생성 후 질문을 입력하세요.' }
  ],
  kbChatInput: '',
  isChatting: false,
  kbStats: null
})

// Helpers
function formatKBSize(bytes) {
  if (!bytes) return '-'
  const mb = bytes / (1024 * 1024)
  return mb > 1 ? `${mb.toFixed(1)} MB` : `${(bytes / 1024).toFixed(1)} KB`
}

function getQualityColor(score) {
  if (score >= 80) return '#7ee787'
  if (score >= 60) return '#d29922'
  return '#ffa198'
}

function formatDate(dateString) {
  if (!dateString) return '-'
  return new Date(dateString).toLocaleString()
}

function normalizeKBResponse(data) {
  if (!data) return null
  const payload = data.kb_json || {}

  return {
    id: data.id,
    version: data.version,
    country_id: data.country_id,
    created_at: data.created_at,
    generated_at: payload.generated_at || data.created_at,
    country_code: payload.country_code,
    documents: payload.documents || {},
    documents_count: payload.document_count || payload.documents_count || (payload.documents ? Object.keys(payload.documents).length : null),
    vector_db: payload.vector_db || payload.vector_db_info || {},
    raw: data
  }
}

function withAuth(init = {}) {
  const token = localStorage.getItem('token')
  const headers = { ...(init.headers || {}) }
  if (token) {
    headers.Authorization = `Bearer ${token}`
  }
  return { ...init, headers }
}

// Actions
function setKBStatus(message, type) {
  state.kbStatus = { message, type }
}

function clearKBStatus(delay = 3000) {
  setTimeout(() => {
    state.kbStatus = { message: '', type: '' }
  }, delay)
}

function resetKB() {
  state.kbData = null
  state.kbVersions = []
  state.selectedKbVersion = null
  state.kbChatMessages = [
    { role: 'system', content: 'KB 생성 후 질문을 입력하세요.' }
  ]
}

async function loadLatestKB(countryId) {
  if (!countryId) return
  setKBStatus('<span class="spinner"></span>KB 로드 중...', 'info')

  try {
    const res = await fetch(`${VITE_API_BASE_URL}/admin/countries/${countryId}/kb`, withAuth())
    if (!res.ok) {
      state.kbData = null
      state.kbVersions = []
      setKBStatus('KB 데이터가 없습니다.', 'info')
      clearKBStatus(3000)
      return
    }

    const data = await res.json()
    const normalized = normalizeKBResponse(data)
    state.kbData = normalized
    state.kbVersions = normalized ? [normalized, ...state.kbVersions.filter(v => v.id !== normalized.id)] : []
    state.selectedKbVersion = normalized?.id || null
    setKBStatus('', '')
  } catch (err) {
    setKBStatus(`✗ KB 불러오기 실패: ${err.message}`, 'error')
    clearKBStatus(5000)
  }
}

async function loadKBVersions(countryId) {
  if (!countryId) return []
  try {
    const res = await fetch(`${VITE_API_BASE_URL}/admin/countries/${countryId}/kb/versions`, withAuth())
    const data = await res.json().catch(() => [])
    if (!res.ok) {
      throw new Error(Array.isArray(data) ? 'KB 버전 정보를 불러올 수 없습니다.' : (data.message || `status ${res.status}`))
    }
    const normalized = Array.isArray(data) ? data.map(normalizeKBResponse).filter(Boolean) : []
    state.kbVersions = normalized
    if (!state.kbData && normalized.length > 0) {
      state.kbData = normalized[0]
      state.selectedKbVersion = normalized[0].id
    }
    return normalized
  } catch (err) {
    setKBStatus(`✗ KB 버전 목록 불러오기 실패: ${err.message}`, 'error')
    clearKBStatus(4000)
    return []
  }
}

async function generateKB(countryId, documentCount = null) {
  if (!countryId) return null
  state.kbData = null
  setKBStatus('<span class="spinner"></span>KB 생성 중...', 'info')

  try {
    const payload = documentCount ? { document_count: documentCount } : {}
    const requestInit = { method: 'POST' }
    if (Object.keys(payload).length > 0) {
      requestInit.headers = { 'Content-Type': 'application/json' }
      requestInit.body = JSON.stringify(payload)
    }

    const res = await fetch(`${VITE_API_BASE_URL}/admin/countries/${countryId}/kb`, withAuth(requestInit))

    if (!res.ok) {
      const message = await res.text()
      throw new Error(message || `status ${res.status}`)
    }

    const data = await res.json()
    const normalized = normalizeKBResponse(data)
    state.kbData = normalized
    state.kbVersions = normalized ? [normalized, ...state.kbVersions.filter(v => v.id !== normalized.id)] : state.kbVersions
    state.selectedKbVersion = normalized?.id ?? null
    setKBStatus(`✓ KB 생성 완료${normalized?.version ? ` (버전: v${normalized.version})` : ''}`, 'added')
    clearKBStatus()
    return data
  } catch (err) {
    setKBStatus(`✗ KB 생성 실패: ${err.message}`, 'error')
    clearKBStatus(5000)
    return null
  }
}

async function deleteKB(countryId) {
  if (!countryId) return false
  setKBStatus('<span class="spinner"></span>KB 삭제 중...', 'info')

  try {
    const res = await fetch(`${VITE_API_BASE_URL}/admin/countries/${countryId}/kb`, withAuth({
      method: 'DELETE'
    }))
    const data = await res.json().catch(() => ({}))
    if (!res.ok) {
      throw new Error(data.message || `status ${res.status}`)
    }

    resetKB()
    setKBStatus(`✓ KB 삭제 완료 (${data.deleted_versions ?? 0}건)`, 'deleted')
    clearKBStatus()
    return true
  } catch (err) {
    setKBStatus(`✗ KB 삭제 실패: ${err.message}`, 'error')
    clearKBStatus(5000)
    return false
  }
}

async function sendKbMessage(country, topK = 5) {
  if (!state.kbChatInput.trim() || state.isChatting) return

  const userMessage = state.kbChatInput
  state.kbChatMessages.push({ role: 'user', content: userMessage })
  state.kbChatInput = ''
  state.isChatting = true

  const countryCode = typeof country === 'string'
    ? country
    : (country?.code || country?.country_code || country?.isoCode || country?.iso_code || country?.id)
  if (!countryCode) {
    state.kbChatMessages.push({ role: 'system', content: '국가 코드가 없어 검색할 수 없습니다.' })
    state.isChatting = false
    return
  }

  try {
    const k = Math.min(Math.max(Number(topK) || 5, 1), 50)
    const searchUrl = `${VITE_API_BASE_URL}/fastapi/kb/search/${encodeURIComponent(countryCode)}?q=${encodeURIComponent(userMessage)}&top_k=${k}&with_answer=true`
    const res = await fetch(searchUrl, withAuth())

    if (!res.ok) {
      const message = await res.text()
      throw new Error(message || `status ${res.status}`)
    }

    const data = await res.json()
    const hits = Array.isArray(data.hits) ? data.hits : []
    const answer = data.answer || data.answer_text || ''
    const answerText = answer || (hits[0]?.text ? hits[0].text : '응답이 없습니다.')

    const lines = [answerText]
    if (hits.length > 0) {
      lines.push('------ 출처 (상위 3개) ------')
      hits.slice(0, 3).forEach((hit, index) => {
        const snippet = hit.text || ''
        const filename = hit.file_name || hit.filename || hit.doc_id || ''
        const score = typeof hit.score === 'number' ? ` (score: ${hit.score.toFixed(3)})` : ''
        const parts = [`${index + 1}. ${snippet}${score}`]
        if (filename) {
          parts.push(`   - ${filename}`)
        }
        lines.push(parts.join('\n'))
      })
    }

    state.kbChatMessages.push({ role: 'system', content: lines.join('\n\n') })
  } catch (err) {
    state.kbChatMessages.push({ role: 'system', content: `KB 검색 실패: ${err.message}` })
  } finally {
    state.isChatting = false
  }
}

async function loadKBStats() {
  try {
    const res = await fetch(`${VITE_API_BASE_URL}/admin/kb/stats`, withAuth())
    const data = await res.json().catch(() => ({}))
    if (!res.ok) {
      throw new Error(data.message || `status ${res.status}`)
    }
    state.kbStats = data
    return data
  } catch (err) {
    setKBStatus(`KB 통계 조회 실패: ${err.message}`, 'error')
    clearKBStatus(4000)
    return null
  }
}

function selectKBVersion(id) {
  const targetId = typeof id === 'string' ? (Number(id) || id) : id
  const version = state.kbVersions.find(v => v.id === targetId)
  if (version) {
    state.kbData = version
    state.selectedKbVersion = targetId

    state.kbChatMessages.push({
      role: 'system',
      content: '(KB 버전이 변경되었습니다.)'
    })
  }
}

export function useKBStore() {
  return {
    state,
    formatKBSize,
    getQualityColor,
    formatDate,
    setKBStatus,
    clearKBStatus,
    resetKB,
    loadLatestKB,
    loadKBVersions,
    generateKB,
    deleteKB,
    sendKbMessage,
    selectKBVersion,
    loadKBStats
  }
}
