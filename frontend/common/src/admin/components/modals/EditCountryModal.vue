<template>
  <div v-if="show" class="modal-overlay" @click="$emit('close')">
    <div class="modal-content" @click.stop>
      <h3>국가 수정</h3>
      <div class="form-group">
        <label>국가명</label>
        <input 
          v-model="name"
          type="text" 
          placeholder="국가명을 입력하세요"
        />
      </div>
      <div class="form-group">
        <label>국가 코드</label>
        <input 
          v-model="code"
          type="text" 
          placeholder="국가 코드를 입력하세요"
        />
      </div>
      <div class="form-group">
        <label>상태</label>
        <select v-model="status" style="width:100%;padding:8px 10px;background:#0d1117;border:1px solid #30363d;border-radius:6px;color:#c9d1d9;font-size:13px;">
          <option value="active">active</option>
          <option value="inactive">inactive</option>
        </select>
      </div>
      <div v-if="message.text" :class="['status-message', message.type]" v-html="message.text"></div>
      <div class="modal-actions">
        <button class="secondary" @click="$emit('close')">취소</button>
        <button @click="handleSave">저장</button>
      </div>
    </div>
  </div>
</template>

<script setup>
import { ref, watch } from 'vue'
import { useCountryStore } from '../../stores/countryStore'

const props = defineProps({
  show: {
    type: Boolean,
    default: false
  },
  country: {
    type: Object,
    default: null
  }
})

const emit = defineEmits(['close', 'saved'])

const countryStore = useCountryStore()
const name = ref('')
const code = ref('')
const status = ref('active')
const message = ref({ text: '', type: '' })

watch(() => props.country, (newCountry) => {
  if (newCountry) {
    name.value = newCountry.name
    code.value = newCountry.code
    status.value = newCountry.status || 'active'
    message.value = { text: '', type: '' }
  }
}, { immediate: true })

async function handleSave() {
  const trimmedName = name.value.trim()
  const trimmedCode = code.value.trim().toUpperCase()
  
  if (!trimmedName || !trimmedCode) {
    alert('국가명과 국가 코드를 모두 입력해주세요.')
    return
  }
  
  if (props.country) {
    try {
      message.value = { text: '<span class="spinner"></span>저장 중...', type: 'info' }
      await countryStore.updateCountry(props.country.id, {
        name: trimmedName,
        code: trimmedCode,
        status: status.value
      })
      message.value = { text: '✓ 저장되었습니다.', type: 'success' }
      setTimeout(() => {
        emit('saved')
        emit('close')
      }, 600)
    } catch (err) {
      message.value = { text: `✗ 저장 실패: ${err.message}`, type: 'error' }
    }
  }
}
</script>

<style>
/* Scoped styles removed to use global style.css */
</style>
