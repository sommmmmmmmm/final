import { reactive } from 'vue'

const VITE_API_BASE_URL = 'http://localhost:8080'

const state = reactive({
  allDocuments: [],
  countryDocumentsMap: {},
  isSearching: false,
  crawlStatus: { message: '', type: '' }
})

const reviewStatusText = {
  approved: '승인',
  rejected: '거부',
  pending: '검토중'
}

function normalizeReviewStatus(status) {
  return (status || '').toString().toLowerCase()
}

function withAuth(init = {}) {
  const token = localStorage.getItem('token')
  const headers = { ...(init.headers || {}) }
  if (token) {
    headers.Authorization = `Bearer ${token}`
  }
  return { ...init, headers }
}

// Helpers
function isPDF(url) {
  if (!url) return false
  const lowerUrl = url.toLowerCase()
  return lowerUrl.endsWith('.pdf') ||
    lowerUrl.includes('.pdf?') ||
    lowerUrl.includes('/pdf/') ||
    lowerUrl.includes('filetype=pdf')
}

function formatDate(dateString) {
  if (!dateString) return '-'
  return new Date(dateString).toLocaleString()
}

function getStatusColor(statusText) {
  if (statusText === '업로드') return '#3fb950'
  if (statusText === 'PDF') return '#58a6ff'
  if (statusText === 'URL') return '#8b949e'
  return '#8b949e'
}

function setCrawlStatus(message, type) {
  state.crawlStatus = { message, type }
}

function clearCrawlStatus(delay = 3000) {
  setTimeout(() => {
    state.crawlStatus = { message: '', type: '' }
  }, delay)
}

async function fetchTavilyDocs(countryId, type) {
  try {
    const res = await fetch(`${VITE_API_BASE_URL}/admin/countries/${countryId}/tavily-documents/${type}`, withAuth())
    return res.ok ? await res.json() : []
  } catch (err) {
    return []
  }
}

function mapTavilyDoc(doc, matchInfo = null) {
  if (!doc) return null
  const isPDFDoc = isPDF(doc.url)
  const reviewStatus = normalizeReviewStatus(matchInfo?.review_status || doc.review_status)
  const hasMatchedFile = !!matchInfo?.s3
  const statusText = hasMatchedFile
    ? '매칭됨'
    : (reviewStatusText[reviewStatus] || (isPDFDoc ? 'PDF' : 'URL'))
  const statusClass = hasMatchedFile
    ? 'status-uploaded'
    : (reviewStatus === 'approved'
      ? 'status-uploaded'
      : (reviewStatus === 'rejected' ? 'status-rejected' : (isPDFDoc ? 'status-pdf' : 'status-url')))

  return {
    id: doc.id,
    tavilyId: doc.id,
    type: 'tavily',
    key: `tavily-${doc.id}`,
    title: doc.title || 'Untitled',
    url: doc.url,
    reviewStatus,
    statusClass,
    statusText,
    rejectionReason: matchInfo?.rejection_reason || doc.rejection_reason || '',
    isUploaded: hasMatchedFile,
    canUpload: !hasMatchedFile,
    canSelect: true,
    s3: matchInfo?.s3 || null,
    match: matchInfo?.match || null,
    date: doc.reviewed_at ? formatDate(doc.reviewed_at) : '-'
  }
}

function mapUploadedDoc(docWithMatch) {
  if (!docWithMatch || !docWithMatch.s3) return null
  const s3 = docWithMatch.s3
  const tavily = docWithMatch.tavily
  const status = (s3.status || '').toUpperCase()
  const isUploaded = status === 'UPLOADED' || status === 'EXISTING'
  const reviewStatus = normalizeReviewStatus(docWithMatch.review_status || tavily?.review_status)

  return {
    id: s3.id,
    regulationId: s3.id,
    tavilyId: s3.tavily_doc_id || tavily?.id,
    type: 'regulation',
    key: `regulation-${s3.id}`,
    title: s3.file_name || tavily?.title || '파일',
    url: tavily?.url || s3.s3_path || null,
    status,
    reviewStatus,
    statusClass: isUploaded ? 'status-uploaded' : 'status-pending',
    statusText: isUploaded ? '업로드됨' : '미업로드',
    isUploaded,
    canUpload: !isUploaded,
    canSelect: true,
    date: formatDate(s3.uploaded_at)
  }
}

function mapCrawledDoc(doc, crawledAt, index) {
  if (!doc) return null
  const url = doc.download_url || doc.url
  const isPDFDoc = isPDF(url)
  const docId = doc.id || url || `${Date.now()}-${index}`

  return {
    id: docId,
    type: 'crawled',
    key: `crawled-${docId}`,
    title: doc.title || doc.file_name || '문서',
    url,
    status: 'CRAWLED',
    statusClass: isPDFDoc ? 'status-pdf' : 'status-url',
    statusText: isPDFDoc ? 'PDF' : 'URL',
    isUploaded: false,
    canUpload: false,
    canSelect: false,
    date: crawledAt ? formatDate(crawledAt) : new Date().toLocaleString()
  }
}

async function loadAllDocuments(countryId) {
  if (!countryId) return

  setCrawlStatus('<span class="spinner"></span>문서 목록 로드 중...', 'info')

  try {
    const uploadedRes = await fetch(`${VITE_API_BASE_URL}/admin/countries/${countryId}/documents`, withAuth())
    const uploadedDocs = uploadedRes.ok ? await uploadedRes.json() : []

    // tavily_doc_id와 s3 매칭을 map으로 저장
    const tavilyMatchMap = new Map()
    uploadedDocs.forEach(doc => {
      const tavilyId = doc?.tavily?.id || doc?.match?.tavily_doc_id || doc?.s3?.tavily_doc_id
      if (tavilyId) {
        tavilyMatchMap.set(tavilyId, doc)
      }
    })

    const [tavilyPending, tavilyApproved, tavilyRejected] = await Promise.all([
      fetchTavilyDocs(countryId, 'pending'),
      fetchTavilyDocs(countryId, 'approved'),
      fetchTavilyDocs(countryId, 'rejected')
    ])

    const combined = []
    const seen = new Set()
    const addDoc = doc => {
      if (!doc) return
      const key = doc.key || `${doc.type || 'doc'}-${doc.id}`
      if (seen.has(key)) return
      seen.add(key)
      combined.push(doc)
    }

      ;[...tavilyPending, ...tavilyApproved, ...tavilyRejected].forEach(doc => addDoc(mapTavilyDoc(doc, tavilyMatchMap.get(doc?.id))))

    state.allDocuments = combined

    if (combined.length > 0) {
      setCrawlStatus(`✓ ${combined.length}개 문서 로드됨`, 'success')
      clearCrawlStatus()
    } else {
      setCrawlStatus('문서가 없습니다.', 'info')
      clearCrawlStatus(2000)
    }
  } catch (err) {
    setCrawlStatus(`✗ 문서 로드 실패: ${err.message}`, 'error')
    clearCrawlStatus(5000)
  }
}

async function crawlDocuments(countryId) {
  if (!countryId) return

  state.isSearching = true
  setCrawlStatus('<span class="spinner"></span>문서 크롤링 중...', 'info')

  try {
    const res = await fetch(`${VITE_API_BASE_URL}/admin/countries/${countryId}/crawl?maxResults=10`, withAuth({
      method: 'POST'
    }))

    if (!res.ok) {
      const message = await res.text()
      throw new Error(message || `status ${res.status}`)
    }

    const data = await res.json()
    const crawledCount = Array.isArray(data.documents) ? data.documents.length : 0

    setCrawlStatus(`✓ ${crawledCount}개 문서 크롤링 완료.`, 'info')
    await loadAllDocuments(countryId)
  } catch (err) {
    setCrawlStatus(`✗ 문서 크롤링 실패: ${err.message}`, 'error')
    clearCrawlStatus(5000)
  } finally {
    state.isSearching = false
  }
}

function clearDocuments() {
  state.allDocuments = []
}

async function uploadDocumentFile(docId, file, country, docType = 'regulation') {
  if (!docId || !file || !country?.id) return

  setCrawlStatus('<span class="spinner"></span>파일 업로드 중...', 'info')
  const formData = new FormData()
  formData.append('file', file)

  const endpoint = docType === 'tavily'
    ? `${VITE_API_BASE_URL}/admin/countries/${country.id}/tavily-documents/${docId}/upload`
    : `${VITE_API_BASE_URL}/admin/documents/${docId}/upload`

  try {
    const res = await fetch(endpoint, withAuth({
      method: 'POST',
      body: formData
    }))

    const data = await res.json().catch(() => ({}))
    if (!res.ok) {
      throw new Error(data.message || `status ${res.status}`)
    }

    setCrawlStatus(`✓ ${file.name} 업로드 완료`, 'success')
    await loadAllDocuments(country.id)
  } catch (err) {
    setCrawlStatus(`✗ 업로드 실패: ${err.message}`, 'error')
  } finally {
    clearCrawlStatus(4000)
  }
}

async function uploadDocumentsForCountry(country, files = [], title = '') {
  if (!country?.id) {
    throw new Error('국가 정보가 필요합니다.')
  }

  const validFiles = Array.from(files).filter(Boolean)
  if (validFiles.length === 0) {
    throw new Error('업로드할 파일이 없습니다.')
  }

  const uploaded = []
  const failed = []

  for (const file of validFiles) {
    const formData = new FormData()
    formData.append('file', file)
    if (title) {
      formData.append('title', title)
    }

    try {
      const res = await fetch(`${VITE_API_BASE_URL}/admin/countries/${country.id}/documents`, withAuth({
        method: 'POST',
        body: formData
      }))
      const data = await res.json().catch(() => ({}))
      if (!res.ok) {
        throw new Error(data.message || `status ${res.status}`)
      }
      uploaded.push({ name: file.name, data })
    } catch (err) {
      failed.push({ name: file.name, reason: err.message })
    }
  }

  await loadAllDocuments(country.id)
  return { uploaded, failed }
}

async function deleteDocument(countryId, doc) {
  if (!doc || !countryId) return false
  const isTavily = doc.type === 'tavily'
  const targetId = isTavily ? (doc.tavilyId || doc.id) : (doc.regulationId || doc.id)
  const endpoint = isTavily
    ? `${VITE_API_BASE_URL}/admin/countries/${countryId}/tavily-documents/${targetId}`
    : `${VITE_API_BASE_URL}/admin/countries/${countryId}/documents/${targetId}`

  const res = await fetch(endpoint, withAuth({ method: 'DELETE' }))
  if (!res.ok && res.status !== 204) {
    const data = await res.json().catch(() => ({}))
    throw new Error(data.message || `status ${res.status}`)
  }
  state.allDocuments = state.allDocuments.filter(d => d.key !== doc.key)
  return true
}

async function bulkDeleteDocuments(tavilyIds = [], regulationIds = []) {
  const payload = {
    tavily_doc_ids: tavilyIds.filter(Boolean),
    regulation_doc_ids: regulationIds.filter(Boolean)
  }
  if (payload.tavily_doc_ids.length === 0 && payload.regulation_doc_ids.length === 0) return null

  const res = await fetch(`${VITE_API_BASE_URL}/admin/documents/batch-delete`, withAuth({
    method: 'POST',
    headers: { 'Content-Type': 'application/json' },
    body: JSON.stringify(payload)
  }))
  const data = await res.json().catch(() => ({}))
  if (!res.ok) {
    throw new Error(data.message || `status ${res.status}`)
  }
  return data
}

async function approveTavilyDocument(docId) {
  const res = await fetch(`${VITE_API_BASE_URL}/admin/tavily-documents/${docId}/approve`, withAuth({
    method: 'POST'
  }))
  const data = await res.json().catch(() => ({}))
  if (!res.ok) {
    throw new Error(data.message || `status ${res.status}`)
  }
  return data
}

async function rejectTavilyDocument(docId, reason = '') {
  const res = await fetch(`${VITE_API_BASE_URL}/admin/tavily-documents/${docId}/reject`, withAuth({
    method: 'POST',
    headers: { 'Content-Type': 'application/json' },
    body: JSON.stringify(reason ? { rejection_reason: reason } : {})
  }))
  const data = await res.json().catch(() => ({}))
  if (!res.ok) {
    throw new Error(data.message || `status ${res.status}`)
  }
  return data
}

async function batchApproveTavilyDocuments(docIds = []) {
  const ids = docIds.filter(Boolean)
  if (ids.length === 0) return []
  const res = await fetch(`${VITE_API_BASE_URL}/admin/tavily-documents/batch-approve`, withAuth({
    method: 'POST',
    headers: { 'Content-Type': 'application/json' },
    body: JSON.stringify(ids)
  }))
  const data = await res.json().catch(() => ({}))
  if (!res.ok) {
    throw new Error(data.message || `status ${res.status}`)
  }
  return data
}

async function batchRejectTavilyDocuments(docIds = [], reason = '') {
  const ids = docIds.filter(Boolean)
  if (ids.length === 0) return []
  const res = await fetch(`${VITE_API_BASE_URL}/admin/tavily-documents/batch-reject`, withAuth({
    method: 'POST',
    headers: { 'Content-Type': 'application/json' },
    body: JSON.stringify({ document_ids: ids, rejection_reason: reason })
  }))
  const data = await res.json().catch(() => ({}))
  if (!res.ok) {
    throw new Error(data.message || `status ${res.status}`)
  }
  return data
}

async function updateDocumentTitle(countryId, documentId, title) {
  if (!countryId || !documentId) return null
  const res = await fetch(`${VITE_API_BASE_URL}/admin/countries/${countryId}/documents/${documentId}`, withAuth({
    method: 'PUT',
    headers: { 'Content-Type': 'application/json' },
    body: JSON.stringify({ title })
  }))
  const data = await res.json().catch(() => ({}))
  if (!res.ok) {
    throw new Error(data.message || `status ${res.status}`)
  }
  return data
}

async function patchTavilyDocument(countryId, documentId, payload = {}) {
  const res = await fetch(`${VITE_API_BASE_URL}/admin/countries/${countryId}/tavily-documents/${documentId}`, withAuth({
    method: 'PATCH',
    headers: { 'Content-Type': 'application/json' },
    body: JSON.stringify(payload)
  }))
  const data = await res.json().catch(() => ({}))
  if (!res.ok) {
    throw new Error(data.message || `status ${res.status}`)
  }
  return data
}

export function useDocumentStore() {
  return {
    state,
    isPDF,
    formatDate,
    getStatusColor,
    loadAllDocuments,
    crawlDocuments,
    clearDocuments,
    uploadDocumentFile,
    uploadDocumentsForCountry,
    setCrawlStatus,
    clearCrawlStatus,
    deleteDocument,
    bulkDeleteDocuments,
    approveTavilyDocument,
    rejectTavilyDocument,
    batchApproveTavilyDocuments,
    batchRejectTavilyDocuments,
    updateDocumentTitle,
    patchTavilyDocument
  }
}
