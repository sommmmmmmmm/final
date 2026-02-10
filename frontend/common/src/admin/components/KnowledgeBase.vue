<template>
  <div style="height:100%;display:flex;flex-direction:column;gap:12px;">
    <div class="kb-notice" style="background:#0d1117;border:1px solid #30363d;border-radius:8px;color:#8b949e;font-size:13px;padding:12px;">
      NOTICE
    </div>
    <div v-if="documentStore.state.allDocuments.length === 0" class="kb-notice" style="background:#0d1117;border:1px solid #30363d;border-radius:8px;color:#8b949e;font-size:13px;padding:12px;">
      업로드된 문서가 없으면 KB 생성/검색 결과가 비어 있을 수 있습니다.
    </div>

    <div class="kb-actions" style="display:flex;gap:8px;align-items:center;flex-wrap:wrap;">
      <div style="display:flex;gap:6px;align-items:center;flex-wrap:wrap;">
        <input 
          v-model.number="documentCount"
          type="number" 
          min="0"
          placeholder="문서 수 (선택)"
          style="width:170px;padding:8px 10px;background:#0d1117;border:1px solid #30363d;border-radius:6px;color:#c9d1d9;font-size:12px;"
        />
        <button @click="handleGenerate" :disabled="isGenerating">KB 생성</button>
        <button class="secondary" @click="handleReload">새로고침</button>
        <button class="danger" :disabled="!kbStore.state.kbData" @click="handleDelete">KB 삭제</button>
      </div>
      <div style="display:flex;gap:6px;align-items:center;flex-wrap:wrap;">
        <span style="font-size:12px;color:#8b949e;">버전 : </span>
        <select 
          v-model="selectedVersion"
          @change="handleVersionChange"
          style="background:#0d1117;border:1px solid #30363d;color:#c9d1d9;padding:8px 10px;border-radius:6px;font-size:12px;min-width:200px;"
        >
          <option value="">버전 선택</option>
          <option v-for="ver in kbStore.state.kbVersions" :key="ver.id" :value="ver.id">
            v{{ ver.version || ver.id }} · {{ formatDate(ver.created_at) }}
          </option>
        </select>
      </div>
    </div>

    <div v-if="kbStore.state.kbStatus.message" :class="['status-message', kbStore.state.kbStatus.type]" v-html="kbStore.state.kbStatus.message"></div>

    <div style="display:grid;grid-template-columns:repeat(auto-fit, minmax(260px, 1fr));gap:12px;">
      <div class="kb-status-card">
        <div style="font-weight:600;margin-bottom:6px;">현재 KB</div>
        <div v-if="kbStore.state.kbData">
          <div class="kb-stat"><span>버전</span><strong>v{{ kbStore.state.kbData.version }}</strong></div>
          <div class="kb-stat"><span>생성일</span><span>{{ formatDate(kbStore.state.kbData.created_at) }}</span></div>
          <div class="kb-stat"><span>문서 수</span><span>{{ kbStore.state.kbData.documents_count ?? '-' }}</span></div>
          <div class="kb-stat"><span>벡터 DB</span><span>{{ kbStore.state.kbData.vector_db?.provider || 'N/A' }}</span></div>
        </div>
        <div v-else style="color:#8b949e;">KB가 없습니다. 생성 버튼을 눌러 생성하세요.</div>
      </div>

      <div class="kb-status-card">
        <div style="font-weight:600;margin-bottom:6px;">KB 통계</div>
        <div v-if="kbStore.state.kbStats">
          <div class="kb-stat"><span>총 문서</span><strong>{{ kbStore.state.kbStats.total_documents ?? '-' }}</strong></div>
          <div class="kb-stat"><span>총 벡터</span><strong>{{ kbStore.state.kbStats.total_vectors ?? '-' }}</strong></div>
        </div>
        <div v-else style="color:#8b949e;">통계 정보를 불러오는 중이거나 없습니다.</div>
      </div>
    </div>

    <div style="flex:1;display:flex;flex-direction:column;background:#0d1117;border:1px solid #30363d;border-radius:8px;overflow:hidden;">
      <div style="padding:0 16px;height:40px;border-bottom:1px solid #30363d;background:#161b22;display:flex;justify-content:space-between;align-items:center;">
        <div style="display:flex;align-items:center;gap:12px;">
          <span style="font-weight:600;font-size:14px;color:#f0f6fc;">KB 질의응답</span>
        </div>
        <div style="color:#8b949e;font-size:12px;">
        </div>
      </div>

      <!-- 메시지 목록 -->
      <div style="flex:1;overflow-y:auto;padding:12px;display:flex;flex-direction:column;gap:12px;" ref="chatMessagesRef">
        <div v-for="(msg, index) in kbStore.state.kbChatMessages" :key="index" :style="{
          alignSelf: msg.role === 'user' ? 'flex-end' : 'flex-start',
          maxWidth: '85%',
          background: msg.role === 'user' ? '#1f6feb' : '#21262d',
          color: '#f0f6fc',
          padding: '6px 10px',
          borderRadius: '12px',
          fontSize: '13px',
          lineHeight: '1.5',
          whiteSpace: 'pre-line'
        }">
          <div v-if="msg.role === 'system'" style="color:#8b949e;font-size:12px;margin-bottom:2px;">
            KB 봇
          </div>
          {{ msg.content }}
        </div>
        <div v-if="kbStore.state.isChatting" style="align-self:flex-start;background:#21262d;padding:6px 10px;border-radius:12px;">
          <span class="spinner"></span> 답변 생성 중...
        </div>
      </div>

      <!-- 입력창 -->
      <div style="padding:12px;border-top:1px solid #30363d;background:#161b22;display:flex;gap:8px;align-items:center;flex-wrap:wrap;">
        <div style="display:flex;align-items:center;gap:4px;font-size:12px;color:#8b949e;white-space:nowrap;">
          <span>Top-K:</span>
          <select v-model.number="topK" style="background:#ffffff;border:1px solid #30363d;color:#24292e;padding:6px 4px;border-radius:6px;font-size:12px;cursor:pointer;">
            <option v-for="n in 10" :key="n" :value="n">{{ n }}</option>
          </select>
        </div>
        <input 
          v-model="kbStore.state.kbChatInput"
          @keyup.enter="handleSendMessage"
          type="text" 
          placeholder="질문을 입력하세요..."
          style="flex:1;min-width:200px;padding:8px 12px;background:#ffffff;border:1px solid #30363d;border-radius:6px;color:#24292e;font-size:13px;"
        />
        <button 
          @click="handleSendMessage"
          :disabled="!kbStore.state.kbChatInput.trim() || kbStore.state.isChatting"
          style="padding:8px 12px;background:#238636;border:1px solid #2ea043;border-radius:6px;color:#fff;font-size:13px;cursor:pointer;"
        >
          전송
        </button>
      </div>
    </div>
  </div>
</template>

<script setup>
import { nextTick, onMounted, ref, watch } from 'vue'
import { useKBStore } from '../stores/kbStore'
import { useDocumentStore } from '../stores/documentStore'

const props = defineProps({
  country: {
    type: Object,
    required: true
  }
})

const kbStore = useKBStore()
const documentStore = useDocumentStore()
const chatMessagesRef = ref(null)
const topK = ref(5)
const documentCount = ref(null)
const selectedVersion = ref('')
const isGenerating = ref(false)
const formatDate = kbStore.formatDate

async function loadKBData() {
  if (!props.country?.id) return
  await kbStore.loadLatestKB(props.country.id)
  await kbStore.loadKBVersions(props.country.id)
  kbStore.loadKBStats()
  selectedVersion.value = kbStore.state.selectedKbVersion || ''
}

async function handleSendMessage() {
  await kbStore.sendKbMessage(props.country, topK.value)
  nextTick(() => {
    if (chatMessagesRef.value) {
      chatMessagesRef.value.scrollTop = chatMessagesRef.value.scrollHeight
    }
  })
}

async function handleGenerate() {
  if (!props.country?.id) return
  isGenerating.value = true
  const count = documentCount.value && Number(documentCount.value) > 0 ? Number(documentCount.value) : null
  try {
    await kbStore.generateKB(props.country.id, count || null)
    await kbStore.loadKBVersions(props.country.id)
    selectedVersion.value = kbStore.state.selectedKbVersion || ''
  } finally {
    isGenerating.value = false
  }
}

async function handleReload() {
  await loadKBData()
}

async function handleDelete() {
  if (!props.country?.id || !kbStore.state.kbData) return
  if (!confirm('현재 KB를 삭제하시겠습니까?')) return
  const deleted = await kbStore.deleteKB(props.country.id)
  if (deleted) {
    await loadKBData()
  }
}

function handleVersionChange() {
  kbStore.selectKBVersion(selectedVersion.value)
}

watch(() => kbStore.state.kbChatMessages, () => {
  nextTick(() => {
    if (chatMessagesRef.value) {
      chatMessagesRef.value.scrollTop = chatMessagesRef.value.scrollHeight
    }
  })
}, { deep: true })

watch(() => props.country, (newCountry) => {
  if (newCountry) {
    kbStore.resetKB()
    loadKBData()
  }
}, { immediate: true })

watch(() => kbStore.state.selectedKbVersion, (val) => {
  selectedVersion.value = val || ''
})

onMounted(() => {
  loadKBData()
})
</script>
