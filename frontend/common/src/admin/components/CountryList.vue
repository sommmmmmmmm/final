<template>
  <div class="section">
    <div class="section-title">
      <div style="white-space:nowrap;">
        국가 선택
        <span style="font-size:14px;color:#8b949e;margin-left:8px;">
          전체 
          <span style="color:#58a6ff;font-weight:bold;font-size:16px;">{{ filteredCountries.length }}</span>
           · 비활성화 
          <span style="color:#f85149;font-weight:bold;font-size:16px;">{{ inactiveCountriesCount }}</span>
        </span>
      </div>
      <div style="display:flex;gap:8px;">
        <button class="secondary" @click="$emit('add-country')">국가 추가</button>
        <button 
          class="danger" 
          @click="handleBulkDelete"
          :disabled="selectedIds.length === 0"
          title="선택한 국가 삭제"
        >
          선택 삭제
        </button>
      </div>
    </div>
    
    <!-- 국가 검색 -->
    <div style="padding:0 0 12px 0;position:relative;">
      <svg style="position:absolute;left:10px;top:50%;transform:translateY(-65%);color:#8b949e;" width="14" height="14" viewBox="0 0 24 24" fill="none" xmlns="http://www.w3.org/2000/svg">
        <path d="M21 21L15 15M17 10C17 13.866 13.866 17 10 17C6.13401 17 3 13.866 3 10C3 6.13401 6.13401 3 10 3C13.866 3 17 6.13401 17 10Z" stroke="currentColor" stroke-width="2" stroke-linecap="round" stroke-linejoin="round"/>
      </svg>
      <input 
        v-model="countryStore.state.countryFilterQuery"
        type="text" 
        placeholder="국가명 검색..."
        style="width:100%;padding:8px 10px 8px 32px;background:#161b22;border:1px solid #30363d;border-radius:6px;color:#c9d1d9;font-size:13px;"
      />
    </div>
    
    <div class="country-list" style="flex:1;overflow-y:auto;padding-bottom:20px;">
      <div 
        v-for="country in filteredCountries" 
        :key="country.id"
        class="country-item"
        :class="{ 
          selected: selectedCountryId === country.id,
          disabled: country.status === 'inactive'
        }"
        @click="handleSelect(country)"
        style="cursor:pointer;"
      >
        <div style="display:flex;gap:8px;align-items:flex-start;flex:1;">
          <input 
            type="checkbox" 
            class="custom-checkbox"
            :value="country.id"
            v-model="selectedIds"
            @click.stop
          />
          <div style="flex:1;">
            <div class="country-name" style="display:flex;align-items:center;gap:6px;">
              {{ country.name }}
              <span :class="['status-pill']" :style="{ background: country.status === 'active' ? '#1f6feb' : '#30363d', color: country.status === 'active' ? '#fff' : '#ffa198' }">
                {{ country.status }}
              </span>
            </div>
            <div class="country-code">{{ country.code }}</div>
            <span v-if="country.status === 'inactive'" style="font-size:10px;color:#f85149;margin-top:4px;display:block;">
              비활성화됨
            </span>
          </div>
        </div>
        <div class="country-actions" style="display:flex;gap:4px;">
          <button class="action-text-btn" @click.stop="$emit('edit-country', country)">수정</button>
          <button 
            class="action-text-btn" 
            :class="{ danger: country.status === 'active' }"
            @click.stop="handleToggleStatus(country)"
          >
            {{ country.status === 'active' ? '비활성' : '활성' }}
          </button>
          <button class="action-text-btn danger" @click.stop="handleDelete(country)">삭제</button>
        </div>
      </div>
    </div>
    
    <div v-if="countryStore.state.countryStatus.message" :class="['status-message', countryStore.state.countryStatus.type]" v-html="countryStore.state.countryStatus.message"></div>
  </div>
</template>

<script setup>
import { ref, watch } from 'vue'
import { useCountryStore } from '../stores/countryStore'

const props = defineProps({
  selectedCountryId: {
    type: Number,
    default: null
  }
})

const emit = defineEmits(['select', 'add-country', 'edit-country'])

const countryStore = useCountryStore()
const { filteredCountries, inactiveCountriesCount } = countryStore
const selectedIds = ref([])

function handleSelect(country) {
  if (countryStore.selectCountry(country)) {
    emit('select', country)
  }
}

async function handleDelete(country) {
  if (!country?.id) return
  if (!confirm(`"${country.name}" 국가를 삭제하시겠습니까?`)) return

  try {
    await countryStore.deleteCountry(country.id)
    selectedIds.value = selectedIds.value.filter(id => id !== country.id)
    emit('select', null)
  } catch (err) {
    countryStore.showCountryMessage(`✗ 삭제 실패: ${err.message}`, 'error')
  }
}

async function handleToggleStatus(country) {
  if (!country?.id) return
  const nextStatus = country.status === 'active' ? 'inactive' : 'active'
  try {
    await countryStore.updateCountryStatus(country.id, nextStatus)
  } catch (err) {
    countryStore.showCountryMessage(`✗ 상태 변경 실패: ${err.message}`, 'error')
  }
}

async function handleBulkDelete() {
  const ids = selectedIds.value.slice()
  if (ids.length === 0) return
  if (!confirm(`선택한 ${ids.length}개 국가를 삭제하시겠습니까?`)) return

  try {
    await countryStore.bulkDeleteCountries(ids)
    selectedIds.value = []
    emit('select', null)
  } catch (err) {
    countryStore.showCountryMessage(`✗ 일괄 삭제 실패: ${err.message}`, 'error')
  }
}

watch(() => countryStore.state.countries, (countries) => {
  const validIds = new Set(countries.map(c => c.id))
  selectedIds.value = selectedIds.value.filter(id => validIds.has(id))
})
</script>
