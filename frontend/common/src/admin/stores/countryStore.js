import { reactive, computed } from 'vue'

const VITE_API_BASE_URL = 'http://localhost:8080'
const allCountriesList = []

const state = reactive({
  countries: [],
  localCountries: [],
  selectedCountry: null,
  countryFilterQuery: '',
  countryStatus: { message: '', type: '' },
  isLoading: false
})

function withAuth(init = {}) {
  const token = localStorage.getItem('token')
  const headers = { ...(init.headers || {}) }
  if (token) {
    headers.Authorization = `Bearer ${token}`
  }
  return { ...init, headers }
}

// Computed
const filteredCountries = computed(() => {
  if (!state.countryFilterQuery) {
    return state.countries
  }
  const query = state.countryFilterQuery.toLowerCase()
  return state.countries.filter(country =>
    country.name.toLowerCase().includes(query) ||
    country.code.toLowerCase().includes(query)
  )
})

const inactiveCountriesCount = computed(() => {
  return state.countries.filter(c => c.status === 'inactive').length
})

// Actions
function loadLocalCountries() {
  state.localCountries = []
}

async function loadCountries() {
  state.isLoading = true
  try {
    const res = await fetch(`${VITE_API_BASE_URL}/admin/countries`, withAuth())
    if (!res.ok) {
      throw new Error(`status ${res.status}`)
    }

    const apiCountries = await res.json()
    state.countries = Array.isArray(apiCountries) ? apiCountries : []

    if (state.selectedCountry) {
      const exists = state.countries.find(c => c.id === state.selectedCountry.id)
      state.selectedCountry = exists || null
    }
  } catch (err) {
    console.error('Failed to load countries:', err)
    showCountryMessage(`✗ ${err.message}`, 'error')
    state.countries = []
  } finally {
    state.isLoading = false
  }
}

function showCountryMessage(message, type) {
  state.countryStatus = { message, type }
  setTimeout(() => {
    state.countryStatus = { message: '', type: '' }
  }, 3000)
}

function selectCountry(country) {
  state.selectedCountry = country
  return true
}

async function createCountry({ name, code, status = 'active' }) {
  if (!name || !code) {
    throw new Error('국가명과 코드를 모두 입력하세요.')
  }

  const payload = {
    name: name.trim(),
    code: code.trim().toUpperCase(),
    status
  }

  const res = await fetch(`${VITE_API_BASE_URL}/admin/countries`, withAuth({
    method: 'POST',
    headers: { 'Content-Type': 'application/json' },
    body: JSON.stringify(payload)
  }))
  const data = await res.json().catch(() => ({}))
  if (!res.ok) {
    throw new Error(data.message || `status ${res.status}`)
  }

  state.countries = [data, ...state.countries.filter(c => c.id !== data.id)]
  state.selectedCountry = data
  showCountryMessage(`✓ ${data.name} 추가`, 'added')
  return data
}

async function updateCountry(countryId, { name, code, status }) {
  if (!countryId) return null
  const payload = {
    name: name?.trim(),
    code: code?.trim().toUpperCase(),
    status
  }

  const res = await fetch(`${VITE_API_BASE_URL}/admin/countries/${countryId}`, withAuth({
    method: 'PUT',
    headers: { 'Content-Type': 'application/json' },
    body: JSON.stringify(payload)
  }))

  const data = await res.json().catch(() => ({}))
  if (!res.ok) {
    throw new Error(data.message || `status ${res.status}`)
  }

  state.countries = state.countries.map(c => (c.id === countryId ? data : c))
  if (state.selectedCountry?.id === countryId) {
    state.selectedCountry = data
  }
  showCountryMessage('✓ 국가 정보가 수정되었습니다.', 'success')
  return data
}

async function updateCountryStatus(countryId, status) {
  if (!countryId || !status) return null

  const res = await fetch(`${VITE_API_BASE_URL}/admin/countries/${countryId}/status`, withAuth({
    method: 'PATCH',
    headers: { 'Content-Type': 'application/json' },
    body: JSON.stringify({ status })
  }))
  const data = await res.json().catch(() => ({}))
  if (!res.ok) {
    throw new Error(data.message || `status ${res.status}`)
  }

  state.countries = state.countries.map(c => (c.id === countryId ? data : c))
  if (state.selectedCountry?.id === countryId) {
    state.selectedCountry = data
  }
  const label = status === 'active' ? '활성화' : '비활성화'
  showCountryMessage(`✓ 국가가 ${label}되었습니다.`, 'info')
  return data
}

async function deleteCountry(countryId) {
  if (!countryId) return false
  const res = await fetch(`${VITE_API_BASE_URL}/admin/countries/${countryId}`, withAuth({
    method: 'DELETE'
  }))

  if (!res.ok) {
    const data = await res.json().catch(() => ({}))
    throw new Error(data.message || `status ${res.status}`)
  }

  state.countries = state.countries.filter(c => c.id !== countryId)
  if (state.selectedCountry?.id === countryId) {
    state.selectedCountry = null
  }
  showCountryMessage('✓ 국가가 삭제되었습니다.', 'deleted')
  return true
}

async function bulkDeleteCountries(ids = []) {
  const validIds = ids.filter(Boolean)
  if (validIds.length === 0) return false

  const res = await fetch(`${VITE_API_BASE_URL}/admin/countries/bulk-delete`, withAuth({
    method: 'POST',
    headers: { 'Content-Type': 'application/json' },
    body: JSON.stringify({ ids: validIds })
  }))
  const data = await res.json().catch(() => ({}))
  if (!res.ok) {
    throw new Error(data.message || `status ${res.status}`)
  }

  state.countries = state.countries.filter(c => !validIds.includes(c.id))
  if (state.selectedCountry && validIds.includes(state.selectedCountry.id)) {
    state.selectedCountry = null
  }
  const deletedCount = typeof data === 'number' ? data : (data?.deleted ?? data?.count ?? validIds.length)
  showCountryMessage(`✓ ${deletedCount}개 국가 삭제`, 'deleted')
  return true
}

export function useCountryStore() {
  return {
    state,
    allCountriesList,
    filteredCountries,
    inactiveCountriesCount,
    loadLocalCountries,
    loadCountries,
    selectCountry,
    showCountryMessage,
    createCountry,
    updateCountry,
    updateCountryStatus,
    deleteCountry,
    bulkDeleteCountries
  }
}
