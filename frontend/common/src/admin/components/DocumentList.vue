<template>
  <div style="height:100%;display:flex;flex-direction:column;">
    <div class="actions" style="display:flex;justify-content:space-between;align-items:center;gap:8px;flex-wrap:wrap;">
      <div style="display:flex;gap:8px;align-items:center;flex-wrap:wrap;">
        <button 
          class="secondary" 
          @click="$emit('showUploadModal')"
          style="padding:6px 12px;min-width:auto;display:flex;align-items:center;gap:6px;"
          title="문서 업로드"
        >
          <span style="font-size:16px;font-weight:600;">+</span>
          <span>업로드</span>
        </button>
        <button 
          class="secondary" 
          @click="handleRefresh"
          style="padding:6px 12px;min-width:auto;display:flex;align-items:center;justify-content:center;gap:6px;"
          title="새로고침"
        >
          <svg width="16" height="16" viewBox="0 0 24 24" fill="none" xmlns="http://www.w3.org/2000/svg">
            <path d="M21 12C21 16.9706 16.9706 21 12 21C7.02944 21 3 16.9706 3 12C3 7.02944 7.02944 3 12 3C14.8273 3 17.35 4.30367 19 6.34267" stroke="white" stroke-width="2" stroke-linecap="round" fill="white" fill-opacity="0.2"/>
            <path d="M21 3V8H16" stroke="white" stroke-width="2" stroke-linecap="round" stroke-linejoin="round" fill="white"/>
          </svg>
          <span>새로고침</span>
        </button>
      </div>
      <div style="display:flex;gap:8px;align-items:center;flex-wrap:wrap;">
        <button class="secondary" :disabled="selectedTavilyIds.length === 0" @click="handleBatchApprove">선택 승인</button>
        <button class="secondary" :disabled="selectedTavilyIds.length === 0" @click="handleBatchReject">선택 거부</button>
        <button class="danger" :disabled="selectedCount === 0" @click="handleBulkDelete">선택 삭제</button>
      </div>
    </div>
    
    <div v-if="documentStore.state.crawlStatus.message" :class="['status-message', documentStore.state.crawlStatus.type]" v-html="documentStore.state.crawlStatus.message"></div>

    <!-- 전체 문서 리스트 -->
    <div v-if="documentStore.state.allDocuments.length > 0" style="overflow-y:auto;flex:1;">
      <table class="docs-table">
        <thead>
          <tr>
            <th width="42" style="text-align:center;">
              <input type="checkbox" :checked="allSelected" @change="toggleSelectAll" />
            </th>
            <th>문서 정보</th>
            <th width="260" style="text-align:center;">상태 / 액션</th>
            <th width="160">일시</th>
          </tr>
        </thead>
        <tbody>
          <tr v-for="doc in documentStore.state.allDocuments" :key="doc.key || `${doc.type}-${doc.id}`">
            <td style="text-align:center;">
              <input 
                type="checkbox" 
                v-model="selectedKeys" 
                :value="doc.key"
                :disabled="!canSelectDoc(doc)"
              />
            </td>
            <td>
              <div style="display:flex;justify-content:space-between;align-items:start;">
                <div style="flex:1;">
                  <div style="display:flex;align-items:center;gap:6px;flex-wrap:wrap;">
                    <div class="doc-title">{{ doc.title }}</div>
                    <span class="status-pill">{{ doc.type === 'tavily' ? 'Tavily' : doc.type === 'regulation' ? '규정' : '크롤링' }}</span>
                    <span v-if="doc.statusText" class="status-pill">{{ doc.statusText }}</span>
                    <span v-if="doc.reviewStatus" class="status-pill" style="background:#30363d;color:#79c0ff;">{{ reviewStatusLabel(doc.reviewStatus) }}</span>
                  </div>
                  <a v-if="doc.url" :href="doc.url" target="_blank" class="doc-url">{{ doc.url }}</a>
                  <div v-if="doc.s3" class="match-info">
                    S3 Checked: {{ doc.s3.file_name || doc.s3.s3_path || doc.s3.id }}
                  </div>
                  <div v-if="doc.rejectionReason" style="font-size:12px;color:#ffa198;margin-top:4px;">거부 사유: {{ doc.rejectionReason }}</div>
                </div>
              </div>
            </td>
            <td style="text-align:center;">
              <div style="display:flex;gap:6px;justify-content:center;flex-wrap:wrap;">
                <button 
                  v-if="doc.canUpload" 
                  class="upload-trigger-btn" 
                  :class="doc.statusClass"
                  @click="triggerUpload(doc)"
                  title="파일 업로드"
                >
                  <span class="default-text">업로드</span>
                  <span class="hover-text">
                    <svg width="14" height="14" viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="2.5" stroke-linecap="round" stroke-linejoin="round">
                      <path d="M21 15v4a2 2 0 0 1-2 2H5a2 2 0 0 1-2-2v-4"></path>
                      <polyline points="17 8 12 3 7 8"></polyline>
                      <line x1="12" y1="3" x2="12" y2="15"></line>
                    </svg>
                  </span>
                </button>
                <span v-else class="status-pill">{{ doc.isUploaded ? '업로드됨' : doc.statusText }}</span>
                <button v-if="doc.type === 'tavily'" class="action-text-btn" @click="handleApprove(doc)">승인</button>
                <button v-if="doc.type === 'tavily'" class="action-text-btn danger" @click="handleReject(doc)">거부</button>
                <button v-if="doc.type !== 'crawled'" class="action-text-btn" @click="handleEditTitle(doc)">제목수정</button>
                <button v-if="doc.type !== 'crawled'" class="action-text-btn danger" @click="handleDelete(doc)">삭제</button>
              </div>
            </td>
            <td style="font-size:12px;">{{ doc.date }}</td>
          </tr>
        </tbody>
      </table>
    </div>
    
    <div v-else class="empty-state" style="padding:20px;display:flex;align-items:center;justify-content:center;height:100%;padding-bottom:10%;">
      "문서 탐색 시작" 버튼을 클릭하여 문서를 검색하세요.
    </div>
    
    <!-- Hidden File Input for individual upload -->
    <input 
      type="file" 
      ref="fileUploadInput" 
      style="display:none" 
      accept=".pdf,.docx,.doc,.txt,.html"
      @change="handleFileUpload" 
    />
  </div>
</template>

<script setup>
import { computed, ref, watch } from 'vue'
import { useDocumentStore } from '../stores/documentStore'

const props = defineProps({
  country: {
    type: Object,
    required: true
  }
})

const emit = defineEmits(['showUploadModal'])

const documentStore = useDocumentStore()
const fileUploadInput = ref(null)
const currentUploadDoc = ref(null)
const selectedKeys = ref([])

const selectedDocs = computed(() => documentStore.state.allDocuments.filter(doc => selectedKeys.value.includes(doc.key)))
const selectedTavilyIds = computed(() => selectedDocs.value.filter(doc => doc.type === 'tavily').map(doc => doc.tavilyId || doc.id))
const selectedRegulationIds = computed(() => selectedDocs.value.filter(doc => doc.type === 'regulation').map(doc => doc.regulationId || doc.id))
const selectedCount = computed(() => selectedDocs.value.length)
const allSelectableKeys = computed(() => documentStore.state.allDocuments.filter(doc => doc.canSelect).map(doc => doc.key))
const allSelected = computed(() => allSelectableKeys.value.length > 0 && selectedKeys.value.length === allSelectableKeys.value.length)

function handleRefresh() {
  documentStore.loadAllDocuments(props.country.id)
  selectedKeys.value = []
}

function canSelectDoc(doc) {
  return !!doc?.canSelect
}

function toggleSelectAll(event) {
  if (event.target.checked) {
    selectedKeys.value = allSelectableKeys.value.slice()
  } else {
    selectedKeys.value = []
  }
}

function triggerUpload(doc) {
  if (!doc?.canUpload) {
    return
  }
  currentUploadDoc.value = {
    id: doc.type === 'tavily' ? (doc.tavilyId || doc.id) : (doc.regulationId || doc.id),
    type: doc.type
  }
  fileUploadInput.value?.click()
}

async function handleFileUpload(event) {
  const file = event.target.files[0]
  if (!file || !currentUploadDoc.value) return
  
  await documentStore.uploadDocumentFile(currentUploadDoc.value.id, file, props.country, currentUploadDoc.value.type)
  
  // Reset
  event.target.value = ''
  currentUploadDoc.value = null
}

async function handleDelete(doc) {
  if (!doc) return
  if (!confirm(`"${doc.title}" 문서를 삭제하시겠습니까?`)) return
  try {
    await documentStore.deleteDocument(props.country.id, doc)
    selectedKeys.value = selectedKeys.value.filter(key => key !== doc.key)
    documentStore.setCrawlStatus('✓ 문서가 삭제되었습니다.', 'deleted')
    documentStore.clearCrawlStatus(3000)
    await documentStore.loadAllDocuments(props.country.id)
  } catch (err) {
    documentStore.setCrawlStatus(`✗ 삭제 실패: ${err.message}`, 'error')
    documentStore.clearCrawlStatus(4000)
  }
}

async function handleBulkDelete() {
  if (selectedCount.value === 0) return
  if (!confirm(`선택한 ${selectedCount.value}개 문서를 삭제하시겠습니까?`)) return

  try {
    await documentStore.bulkDeleteDocuments(selectedTavilyIds.value, selectedRegulationIds.value)
    documentStore.setCrawlStatus('✓ 선택 문서 삭제 완료', 'deleted')
    selectedKeys.value = []
    await documentStore.loadAllDocuments(props.country.id)
  } catch (err) {
    documentStore.setCrawlStatus(`✗ 일괄 삭제 실패: ${err.message}`, 'error')
    documentStore.clearCrawlStatus(4000)
  }
}

async function handleApprove(doc) {
  try {
    await documentStore.approveTavilyDocument(doc.tavilyId || doc.id)
    documentStore.setCrawlStatus('✓ 승인 완료', 'success')
    await documentStore.loadAllDocuments(props.country.id)
  } catch (err) {
    documentStore.setCrawlStatus(`✗ 승인 실패: ${err.message}`, 'error')
    documentStore.clearCrawlStatus(4000)
  }
}

async function handleReject(doc) {
  const reason = prompt('거부 사유를 입력하세요 (선택)', doc.rejectionReason || '')
  try {
    await documentStore.rejectTavilyDocument(doc.tavilyId || doc.id, reason || '')
    documentStore.setCrawlStatus('✓ 거부 처리되었습니다.', 'deleted')
    await documentStore.loadAllDocuments(props.country.id)
  } catch (err) {
    documentStore.setCrawlStatus(`✗ 거부 실패: ${err.message}`, 'error')
    documentStore.clearCrawlStatus(4000)
  }
}

async function handleBatchApprove() {
  if (selectedTavilyIds.value.length === 0) return
  try {
    await documentStore.batchApproveTavilyDocuments(selectedTavilyIds.value)
    documentStore.setCrawlStatus('✓ 선택 Tavily 문서 승인 완료', 'success')
    await documentStore.loadAllDocuments(props.country.id)
  } catch (err) {
    documentStore.setCrawlStatus(`✗ 일괄 승인 실패: ${err.message}`, 'error')
    documentStore.clearCrawlStatus(4000)
  }
}

async function handleBatchReject() {
  if (selectedTavilyIds.value.length === 0) return
  const reason = prompt('거부 사유를 입력하세요 (선택)', '')
  try {
    await documentStore.batchRejectTavilyDocuments(selectedTavilyIds.value, reason || '')
    documentStore.setCrawlStatus('✓ 선택 Tavily 문서 거부 완료', 'deleted')
    await documentStore.loadAllDocuments(props.country.id)
  } catch (err) {
    documentStore.setCrawlStatus(`✗ 일괄 거부 실패: ${err.message}`, 'error')
    documentStore.clearCrawlStatus(4000)
  }
}

async function handleEditTitle(doc) {
  const next = prompt('새 문서 제목을 입력하세요', doc.title)
  if (!next || !next.trim()) return
  try {
    if (doc.type === 'tavily') {
      await documentStore.patchTavilyDocument(props.country.id, doc.tavilyId || doc.id, { title: next.trim() })
    } else {
      await documentStore.updateDocumentTitle(props.country.id, doc.regulationId || doc.id, next.trim())
    }
    documentStore.setCrawlStatus('✓ 제목이 수정되었습니다.', 'success')
    await documentStore.loadAllDocuments(props.country.id)
  } catch (err) {
    documentStore.setCrawlStatus(`✗ 제목 수정 실패: ${err.message}`, 'error')
    documentStore.clearCrawlStatus(4000)
  }
}

function reviewStatusLabel(status) {
  const normalized = (status || '').toLowerCase()
  if (normalized === 'approved') return '검토: 승인'
  if (normalized === 'rejected') return '검토: 거부'
  if (normalized === 'pending') return '검토: 대기'
  return ''
}

watch(() => documentStore.state.allDocuments, (docs) => {
  const validKeys = new Set(docs.map(d => d.key))
  selectedKeys.value = selectedKeys.value.filter(key => validKeys.has(key))
})

watch(() => props.country?.id, () => {
  selectedKeys.value = []
})
</script>

<style scoped>
.actions {
  display: flex;
  justify-content: space-between;
  align-items: center;
}

.upload-trigger-btn {
  display: inline-flex;
  align-items: center;
  justify-content: center;
  min-width: 54px;
  padding: 4px 8px;
  border-radius: 4px;
  font-size: 11px;
  font-weight: 500;
  cursor: pointer;
  transition: all 0.2s;
  background: transparent;
  border: 1px solid #30363d;
  color: #8b949e;
}

.upload-trigger-btn.pdf {
  border-color: #30363d;
}

.upload-trigger-btn.status-pending {
  border-color: #f85149;
  color: #f85149;
}

.upload-trigger-btn .hover-text {
  display: none;
}

.upload-trigger-btn:hover {
  background: #238636;
  border-color: #2ea043;
  color: white;
}

.upload-trigger-btn:hover .default-text {
  display: none;
}

.upload-trigger-btn:hover .hover-text {
  display: inline-flex;
}

.btn-secondary {
  padding: 6px 12px;
  background: #21262d;
  border: 1px solid #30363d;
  color: #c9d1d9;
  border-radius: 6px;
  font-size: 12px;
  cursor: pointer;
  font-weight: 500;
  transition: all 0.2s;
  display: flex;
  align-items: center;
  gap: 6px;
}

.btn-secondary:hover {
  background: #30363d;
}

.btn-danger {
  padding: 6px 12px;
  background: #da3633;
  border: 1px solid #f85149;
  color: #fff;
  border-radius: 6px;
  font-size: 12px;
  cursor: pointer;
  font-weight: 500;
  transition: all 0.2s;
}

.plus-icon {
  font-size: 16px;
  font-weight: 600;
}

.docs-container {
  overflow-y: auto;
  max-height: calc(100vh - 400px);
  margin-top: 12px;
}

.docs-table {
  width: 100%;
  border-collapse: collapse;
}

.docs-table th {
  text-align: left;
  padding: 10px 12px;
  background: #30363d;
  color: #8b949e;
  font-weight: 500;
  font-size: 12px;
  border-bottom: 1px solid #21262d;
}

.docs-table td {
  padding: 10px 12px;
  border-bottom: 1px solid #30363d;
  font-size: 13px;
}

.docs-table tr:hover {
  background: #2d333b;
}

.doc-cell {
  display: flex;
  justify-content: space-between;
  align-items: start;
}

.doc-info {
  flex: 1;
}

.doc-title {
  color: #f0f6fc;
  margin-bottom: 4px;
  font-weight: 500;
}

.doc-url {
  color: #58a6ff;
  font-size: 12px;
  text-decoration: none;
  display: block;
  overflow: hidden;
  text-overflow: ellipsis;
  white-space: nowrap;
}

.doc-url:hover {
  text-decoration: underline;
}

.doc-link-icon {
  color: #8b949e;
  transition: color 0.2s;
}

.doc-link-icon:hover {
  color: #58a6ff;
}

.date-cell {
  font-size: 12px;
}

.btn-pdf {
  margin-left: 8px;
  padding: 4px 8px;
  background: #238636;
  border: 1px solid #2ea043;
  border-radius: 4px;
  color: #fff;
  font-size: 11px;
  cursor: pointer;
  white-space: nowrap;
}

.btn-pdf:hover {
  background: #2ea043;
}

.btn-delete {
  background: none;
  border: none;
  color: #f85149;
  font-size: 20px;
  font-weight: bold;
  cursor: pointer;
  padding: 4px 8px;
  line-height: 1;
  transition: all 0.2s;
}

.btn-delete:hover {
  transform: scale(1.15);
}

.empty-state {
  text-align: center;
  padding: 40px;
  color: #6e7681;
  font-size: 13px;
}

.status-message {
  padding: 12px;
  border-radius: 6px;
  margin-top: 12px;
  font-size: 13px;
  border: 1px solid;
}

.status-message.success {
  background: #033a16;
  border-color: #2ea043;
  color: #7ee787;
}

.status-message.error {
  background: #490202;
  border-color: #f85149;
  color: #ffa198;
}

.status-message.deleted {
  background: #490202;
  border-color: #f85149;
  color: #ffa198;
}

.status-message.added {
  background: #033a16;
  border-color: #2ea043;
  color: #7ee787;
}

.status-message.info {
  background: #051d4d;
  border-color: #1f6feb;
  color: #79c0ff;
}

.status-pill {
  display: inline-flex;
  align-items: center;
  justify-content: center;
  padding: 4px 10px;
  background: #30363d;
  border-radius: 12px;
  color: #8b949e;
  font-size: 11px;
  line-height: 1;
}

.match-info {
  margin-top: 4px;
  font-size: 12px;
  color: #7ee787;
}
</style>
