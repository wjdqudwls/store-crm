<script setup>
import { ref, watch } from 'vue'
import { searchCustomers } from '@/api/customers'
import { daysAgoLabel } from '@/features/customer/customerDetail'
import { useLoadError } from '@/composables/useLoadError'
import GradeBadge from './GradeBadge.vue'
import LoadError from './LoadError.vue'

/**
 * 이름 없이 고객 찾기 (05 1.3, CUS-01). 이름 칸을 비우고 [찾기]·Enter를 누르면
 * 내 매장(본사는 전체) 고객을 마지막 방문 최근순으로 20명씩 보여 준다. 줄을 누르면 고르고, [더보기]로 다음 20명.
 */
const open = defineModel({ type: Boolean, default: false })
const emit = defineEmits(['select'])

const items = ref([])
const page = ref(0)
const totalPages = ref(1)
const total = ref(0)
const loading = ref(false)
const { error, retrying, run } = useLoadError()

async function load(next) {
  loading.value = true
  await run(async () => {
    const res = await searchCustomers('', next)
    items.value = next === 0 ? res.content : [...items.value, ...res.content]
    page.value = res.page
    totalPages.value = res.totalPages
    total.value = res.totalElements
  })
  loading.value = false
}

watch(open, (v) => {
  if (!v) return
  items.value = []
  page.value = 0
  totalPages.value = 1
  total.value = 0
  load(0)
})

function choose(c) {
  open.value = false
  emit('select', c)
}
</script>

<template>
  <el-dialog v-model="open" title="내 매장 고객" width="min(560px, 94vw)" align-center>
    <LoadError :error="error" :busy="retrying" @retry="load(items.length ? page + 1 : 0)" />

    <div v-if="loading && !items.length" class="picker__loading">
      <el-skeleton v-for="i in 3" :key="i" animated :rows="0" class="picker__skeleton" />
    </div>

    <template v-else>
      <p v-if="items.length" class="muted picker__count">
        {{ total }}명 · 마지막 방문이 최근인 순서 · 줄을 누르면 고릅니다
      </p>
      <ul v-if="items.length" class="picker__list" aria-label="고객 목록">
        <li v-for="c in items" :key="c.id">
          <button type="button" class="picker__row" @click="choose(c)">
            <span class="picker__name">{{ c.name }}</span>
            <span class="picker__phone">{{ c.phoneMasked }}</span>
            <GradeBadge :grade="c.grade" />
            <span class="picker__meta">
              마지막 방문 {{ daysAgoLabel(c.lastVisitAt) }} · 담당 {{ c.staffName ?? '없음' }}
            </span>
          </button>
        </li>
      </ul>
      <p v-else-if="!error" class="muted">이 매장에 등록된 고객이 없습니다.</p>

      <div v-if="items.length && page + 1 < totalPages" class="picker__more">
        <el-button :loading="loading" @click="load(page + 1)">더보기</el-button>
      </div>
    </template>
  </el-dialog>
</template>

<style scoped>
.picker__count {
  margin: 0 0 8px;
}
.picker__list {
  list-style: none;
  margin: 0;
  padding: 0;
  max-height: min(60vh, 480px);
  overflow-y: auto;
  border: 1px solid var(--color-border);
  border-radius: 6px;
}
.picker__list li + li {
  border-top: 1px solid var(--color-border);
}
.picker__row {
  display: flex;
  align-items: center;
  flex-wrap: wrap;
  gap: 8px;
  width: 100%;
  min-height: var(--touch-min);
  padding: 6px 12px;
  border: 0;
  background: transparent;
  font: inherit;
  text-align: left;
  cursor: pointer;
}
.picker__row:hover,
.picker__row:focus-visible {
  background: var(--el-color-primary-light-9);
}
.picker__name {
  font-weight: var(--font-weight-semibold);
}
.picker__phone,
.picker__meta {
  color: var(--color-text-muted);
  font-size: var(--font-size-sm);
}
.picker__meta {
  margin-left: auto;
}
.picker__more {
  display: flex;
  justify-content: center;
  margin-top: 12px;
}
.picker__skeleton {
  margin-bottom: 8px;
}
</style>
