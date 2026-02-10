<script setup>
import { ref, onMounted, watch } from 'vue'
import AppHeader from './components/AppHeader.vue'
import CountryList from './components/CountryList.vue'
import CountryDetail from './components/CountryDetail.vue'
import UploadModal from './components/modals/UploadModal.vue'
import AddCountryModal from './components/modals/AddCountryModal.vue'
import EditCountryModal from './components/modals/EditCountryModal.vue'
import { useCountryStore } from './stores/countryStore'

const countryStore = useCountryStore()

const selectedCountry = ref(null)
const showUploadModal = ref(false)
const showAddCountryModal = ref(false)
const showEditCountryModal = ref(false)
const editingCountry = ref(null)

onMounted(() => {
  countryStore.loadLocalCountries()
  countryStore.loadCountries()
})

function handleCountrySelect(country) {
  selectedCountry.value = country
}

function handleDocumentUploaded() {
  // Document is added in store
}

function openEditCountry(country) {
  editingCountry.value = country
  showEditCountryModal.value = true
}

async function handleCountryUpdated() {
  await countryStore.loadCountries()
  selectedCountry.value = countryStore.state.selectedCountry || selectedCountry.value
}

async function handleCountryAdded() {
  await countryStore.loadCountries()
  if (countryStore.state.selectedCountry) {
    selectedCountry.value = countryStore.state.selectedCountry
  }
}

watch(() => countryStore.state.countries, (newCountries) => {
  if (selectedCountry.value) {
    selectedCountry.value = newCountries.find(c => c.id === selectedCountry.value.id) || null
  }
}, { deep: true })
</script>

<template>
  <div class="container">
    <AppHeader />

    <div class="layout">
      <!-- 좌측: 국가 리스트 -->
      <div>
        <CountryList 
          :selectedCountryId="selectedCountry?.id"
          @select="handleCountrySelect"
          @add-country="showAddCountryModal = true"
          @edit-country="openEditCountry"
        />
      </div>

      <!-- 우측: 상세 정보 -->
      <div>
        <CountryDetail 
          v-if="selectedCountry"
          :country="selectedCountry"
          @showUploadModal="showUploadModal = true"
        />
        <div v-else class="section">
          <div class="empty-state">
            <div>국가를 선택하여 상세 정보를 확인하세요</div>
          </div>
        </div>
      </div>
    </div>

    <!-- Modals -->
    <UploadModal 
      :show="showUploadModal"
      :country="selectedCountry"
      @close="showUploadModal = false"
      @uploaded="handleDocumentUploaded"
    />
    <AddCountryModal 
      :show="showAddCountryModal" 
      @close="showAddCountryModal = false" 
      @added="handleCountryAdded" 
    />
    <EditCountryModal 
      :show="showEditCountryModal" 
      :country="editingCountry" 
      @close="showEditCountryModal = false" 
      @saved="handleCountryUpdated" 
    />
  </div>
</template>

<style>
/* Global styles are imported in main.js from style.css */
</style>
