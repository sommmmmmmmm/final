<template>
  <section class="panel panel-wide">
    <h2 class="panel-title">진단 결과</h2>
    <div class="summary-row">
      <div
        v-for="card in summaryCards"
        :key="card.label"
        class="summary-card"
        :class="[
          card.tone,
          card.status === null && 'summary-card-static',
          card.status !== null &&
            selectedSummary === card.status &&
            'summary-card-active',
        ]"
        @click="toggleSummary(card.status)"
      >
        <div class="summary-label">{{ card.label }}</div>
        <div class="summary-value">{{ card.value }}</div>
        <div class="summary-detail">{{ card.detail }}</div>
      </div>
    </div>
    <details class="raw-json" v-if="rawDiagnosisJson">
      <summary>Diagnosis JSON 보기</summary>
      <pre>{{ rawDiagnosisJson }}</pre>
    </details>
    <div class="findings">
      <div
        v-for="finding in filteredFindings"
        :key="finding.id"
        class="finding-card"
        :class="isActive(finding) && 'card-active'"
        @click="onSelect(finding)"
        @mouseenter="onEnter(finding)"
        @mouseleave="onLeave"
      >
        <div class="finding-head">
          <div>
            <div class="finding-title">{{ finding.title }}</div>
          </div>
          <div class="finding-tags">
            <span class="status-pill">{{ statusLabel(finding.severity) }}</span>
            <span
              v-if="finding.isChecklist"
              class="status-pill"
            >
              필수 필드
            </span>
            <span class="chip" :class="finding.categoryTone">{{
              finding.category
            }}</span>
          </div>
        </div>
        <div class="finding-body">
          <div class="law-line" v-if="finding.locationLabel || finding.locationPath">
            위치: {{ finding.locationLabel || finding.locationPath }}
          </div>
          <div class="law-line" v-if="finding.currentValueDisplay">
            현재 값: {{ finding.currentValueDisplay }}
          </div>
          <div class="law-line" v-if="finding.issueType">
            유형: {{ finding.issueType }}
          </div>
          <div class="law-line" v-if="finding.issue">
            {{ finding.issueMessage || finding.issue }}
          </div>
          <div class="law-line" v-if="finding.regulation">
            규정: {{ finding.regulation }}
          </div>
          <div class="law-line" v-if="finding.guidance">
            가이드: {{ finding.guidance }}
          </div>
          <div class="law-line" v-if="finding.rationale">
            근거: {{ finding.rationale }}
          </div>
          <div class="law-line" v-if="finding.lawExcerpt">
            조문: {{ finding.lawExcerpt }}
          </div>
          <div class="law-line" v-if="finding.sourceSnippet">
            증거: "{{ finding.sourceSnippet }}" <span v-if="finding.sourceDoc">({{ finding.sourceDoc }})</span>
          </div>
          <div class="law-line" v-if="finding.valueDisplay">
            {{ finding.valueDisplay }}
          </div>
          <a
            class="text-link"
            v-if="finding.sources && finding.sources.length > 0"
            :href="`#source-${finding.sources[0].doc_id}`"
            target="_blank"
            >원문 보기</a
          >
          <div class="action-box" v-if="finding.action">
            <div class="action-line" v-if="finding.actionInstruction">
              조치: {{ finding.actionInstruction }}
            </div>
            <div class="action-line" v-else-if="finding.action">
              조치: {{ finding.action }}
            </div>
            <div class="action-line" v-if="finding.currentDisplay">
              현재 표시: {{ finding.currentDisplay }}
            </div>
            <div class="action-line" v-if="finding.confidence">
              신뢰도: {{ Math.round(finding.confidence * 100) }}%
            </div>
            <div class="action-line" v-if="finding.suggestedDisplay">
              권장값: {{ finding.suggestedDisplay }}
            </div>
          </div>
        </div>
        <div class="finding-footer">
          <button class="ghost-btn" v-if="finding.hasPatch">
            자동 수정
          </button>
        </div>
      </div>
    </div>
  </section>
</template>
<script setup>
import { computed, ref, watch } from "vue";
const props = defineProps({
  diagnosisData: {
    type: Object,
    default: null,
  },
  checklistItems: {
    type: Array,
    default: () => [],
  },
  hoveredLink: Object,
  selectedTag: String,
  hoverTag: String,
  selectedLink: Object,
});
const emit = defineEmits(["hover-link", "leave-link", "select-link"]);
const onEnter = (finding) => {
  console.log("🔗 진단 Hover:", finding.linkId, finding.affectedTags);
  emit("hover-link", {
    linkId: finding.linkId,
    affectedTags: finding.affectedTags,
  });
};
const onLeave = () => {
  emit("leave-link");
};
const onSelect = (finding) => {
  console.log("🔗 진단 Select:", finding.linkId, finding.affectedTags);
  emit("select-link", {
    linkId: finding.linkId,
    affectedTags: finding.affectedTags,
  });
};
const isActive = (finding) => {
  if (props.hoverTag && finding.category === props.hoverTag) return true;
  if (
    props.hoverTag &&
    Array.isArray(finding.affectedTags) &&
    finding.affectedTags.includes(props.hoverTag)
  )
    return true;
  if (
    props.selectedTag &&
    (finding.category === props.selectedTag ||
      (Array.isArray(finding.affectedTags) &&
        finding.affectedTags.includes(props.selectedTag)))
  )
    return true;
  if (props.hoveredLink && props.hoveredLink.linkId === finding.linkId)
    return true;
  if (props.selectedLink && props.selectedLink.linkId === finding.linkId)
    return true;
  return false;
};
const selectedSummary = ref(null);
const toggleSummary = (status) => {
  if (status === null) {
    selectedSummary.value = null;
    return;
  }
  selectedSummary.value = selectedSummary.value === status ? null : status;
};
const statusLabel = (severity) => {
  if (severity === "pass") return "통과";
  if (severity === "warning") return "경고";
  if (severity === "critical") return "위험";
  if (severity === "info") return "정보";
  return severity || "일반";
};
const getCategoryInfo = (category) => {
  const map = {
    기본정보: { category: "일반 정보", tone: "chip-neutral" },
    "일반 정보": { category: "일반 정보", tone: "chip-neutral" },
    "성분·원재료": { category: "영양 · 단위", tone: "chip-nutrition" },
    알레르겐: { category: "알레르겐", tone: "chip-warn" },
    "영양·단위": { category: "영양 · 단위", tone: "chip-nutrition" },
    "영양 · 단위": { category: "영양 · 단위", tone: "chip-nutrition" },
    "표시·기한": { category: "표기 · 기한", tone: "chip-shelflife" },
    "표기 · 기한": { category: "표기 · 기한", tone: "chip-shelflife" },
    "원산지·공장": { category: "원산지 · 공장", tone: "chip-origin" },
    "원산지 · 공장": { category: "원산지 · 공장", tone: "chip-origin" },
    "첨가물·코드": { category: "첨가물 · 코드", tone: "chip-amber" },
    "첨가물 · 코드": { category: "첨가물 · 코드", tone: "chip-amber" },
    기타: { category: "일반 정보", tone: "chip-neutral" },
  };
  return map[category] || { category: "일반 정보", tone: "chip-neutral" };
};
// ✅ field_path를 정규화하는 함수
const normalizeFieldPath = (fieldPath) => {
  if (!fieldPath) return "";
  // "배합표-원료목록[2].기능" → "배합표-원료목록-2-기능"
  // "제품명" → "제품명"
  return fieldPath
    .replace(/\[(\d+)\]/g, "-$1") // [2] → -2
    .replace(/\./g, "-") // . → -
    .toLowerCase();
};
const displayChecklistValue = (val) => {
  if (val === null || val === undefined) return "";
  if (typeof val === "object") return JSON.stringify(val);
  return String(val);
};
const findings = computed(() => {
  if (!props.diagnosisData || !props.diagnosisData.results) {
    return [];
  }
  const results = props.diagnosisData.results;
  return results.map((item, idx) => {
    const categoryInfo = getCategoryInfo(item.category || "기타");
    // ✅ RAG API 응답 구조 디버깅
    console.log(`🔍 Finding #${idx} 원본 데이터:`, {
      item,
      location: item.location,
      field_path: item.location?.field_path,
      affected_tags: item.affected_tags,
    });
    // ✅ location.field_path를 정규화해서 linkId와 affectedTags 생성
    const fieldPath =
      item.location?.field_path ||
      item.location?.field_id ||
      item.location?.field_label ||
      "";
    const normalizedPath = normalizeFieldPath(fieldPath);
    // ✅ affectedTags 우선순위:
    // 1. item.affected_tags (RAG API가 직접 제공하는 경우)
    // 2. field_path에서 추출한 pathParts
    let affectedTags = [];
    if (item.affected_tags && Array.isArray(item.affected_tags)) {
      affectedTags = item.affected_tags;
    } else if (item.location?.field_id) {
      affectedTags = [item.location.field_id];
    } else if (normalizedPath) {
      affectedTags = normalizedPath
        .split("-")
        .filter((part) => part && part.length > 0 && isNaN(part));
    }
    console.log(`✅ Finding #${idx} 처리 결과:`, {
      fieldPath,
      normalizedPath,
      affectedTags,
      linkId: `diagnosis-${normalizedPath}`,
    });
    const issue = item.issue || {};
    const issueMessage =
      typeof issue === "string" ? issue : issue.message || issue.reason || "";
    const issueType =
      typeof issue === "object" ? issue.type || issue.status : null;

    const action = item.action || {};
    const actionInstruction =
      typeof action === "string" ? action : action.instruction || action.type;
    const suggestedDisplay =
      action.suggested_display || action.suggestedDisplay || null;
    const currentDisplay = action.current_display || action.currentDisplay || null;
    const confidence = action.confidence || item.confidence || null;

    const reference = item.reference || {};
    const sources = reference.sources || item.sources || [];
    const sourceSnippet =
      Array.isArray(sources) && sources.length > 0 ? sources[0].snippet : null;
    const sourceDoc =
      Array.isArray(sources) && sources.length > 0 ? sources[0].doc_id : null;
    const rationale = reference.rationale_text || reference.rationaleText || null;
    const lawExcerpt = reference.law_excerpt || reference.lawExcerpt || null;

    const location = item.location || {};
    const locationLabel = location.field_label || location.section || null;
    const locationPath = location.field_path || location.field_id || null;
    const currentValue =
      location.current_value !== undefined
        ? location.current_value
        : location.currentValue;
    const currentValueDisplay =
      currentValue === undefined || currentValue === null
        ? ""
        : typeof currentValue === "object"
          ? JSON.stringify(currentValue)
          : String(currentValue);

    return {
      id: item.id || `finding-${idx}`,
      title: item.title || "규제 사항",
      severity: item.severity || "warning",
      category: categoryInfo.category,
      categoryTone: categoryInfo.tone,
      linkId: `diagnosis-${normalizedPath || item.id || idx}`,
      affectedTags: affectedTags,
      issue,
      issueMessage,
      issueType,
      locationLabel,
      locationPath,
      currentValueDisplay,
      regulation: reference.regulation || null,
      guidance: reference.guidance || null,
      rationale,
      lawExcerpt,
      sources,
      sourceSnippet,
      sourceDoc,
      action,
      actionInstruction,
      currentDisplay,
      confidence,
      suggestedDisplay,
      patch: item.patch || null,
      hasPatch: item.patch && !item.patch.applied,
    };
  });
});
const checklistFindings = computed(() => {
  if (!props.checklistItems || !props.checklistItems.length) {
    return [];
  }
  return props.checklistItems.map((item, idx) => {
    const path = item.path || item.field || item.id || `field-${idx}`;
    const normalizedPath = normalizeFieldPath(path);
    const tagLabel =
      (Array.isArray(item.tags) && item.tags[0]) || item.category || "기타";
    const categoryInfo = getCategoryInfo(tagLabel);
    const valueDisplay = displayChecklistValue(item.value);
    return {
      id: item.id || `checklist-${idx}`,
      title: path,
      severity: "info",
      category: categoryInfo.category,
      categoryTone: categoryInfo.tone,
      linkId: `checklist-${normalizedPath || idx}`,
      affectedTags: Array.isArray(item.tags) ? item.tags : [],
      issue: item.reason || "보고서 생성 전 필수 확인 항목",
      regulation: item.path ? `필수 필드: ${item.path}` : null,
      guidance: null,
      action: null,
      patch: null,
      hasPatch: false,
      valueDisplay: valueDisplay ? `값: ${valueDisplay}` : "",
      isChecklist: true,
    };
  });
});
const allFindings = computed(() => [
  ...checklistFindings.value,
  ...findings.value,
]);
// ✅ RAG API summary 구조에 맞춰 수정
const summaryCards = computed(() => {
  const summary = props.diagnosisData?.summary || {};
  console.log("🔍 diagnosis.summary:", summary);
  // ✅ RAG API 응답의 실제 필드명 사용
  const totalItems = summary.total_items || 0;
  const passItems = summary.pass_items || 0;
  const warningItems = summary.warning_items || 0;
  const criticalItems = summary.critical_items || 0;
  console.log("📊 Summary 카운트:", {
    totalItems,
    passItems,
    warningItems,
    criticalItems,
  });
  return [
    {
      label: "전체",
      value: String(totalItems),
      detail: "items",
      tone: "tone-overall",
      status: null,
    },
    {
      label: "통과",
      value: String(passItems),
      detail: "items",
      tone: "tone-pass",
      status: "pass",
    },
    {
      label: "경고",
      value: String(warningItems),
      detail: "items",
      tone: "tone-warn",
      status: "warning",
    },
    {
      label: "위험",
      value: String(criticalItems),
      detail: "items",
      tone: "tone-missing",
      status: "critical",
    },
  ];
});
const filteredFindings = computed(() => {
  let checklist = allFindings.value.filter((f) => f.isChecklist);
  let diagnosable = allFindings.value.filter((f) => !f.isChecklist);

  if (props.selectedTag) {
    checklist = checklist.filter((f) => f.category === props.selectedTag);
    diagnosable = diagnosable.filter((f) => f.category === props.selectedTag);
  }
  if (selectedSummary.value) {
    diagnosable = diagnosable.filter(
      (f) => f.severity === selectedSummary.value
    );
  }
  const combined = [...checklist, ...diagnosable];
  console.log(`🔍 filteredFindings: ${combined.length}개`);
  return combined;
});
const rawDiagnosisJson = computed(() => {
  try {
    return JSON.stringify(props.diagnosisData || {}, null, 2);
  } catch (err) {
    return "";
  }
});
// ✅ 데이터 변경 감지
watch(
  () => props.diagnosisData,
  (newData) => {
    console.log("📊 diagnosisData 업데이트됨:", {
      hasSummary: !!newData?.summary,
      resultsCount: newData?.results?.length || 0,
      summaryKeys: newData?.summary ? Object.keys(newData.summary) : [],
    });
  },
  { immediate: true, deep: true }
);
</script>
