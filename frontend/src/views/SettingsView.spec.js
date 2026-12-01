import { beforeEach, describe, expect, it, vi } from 'vitest'
import { flushPromises, mount } from '@vue/test-utils'
import ElementPlus from 'element-plus'
import SettingsView from './SettingsView.vue'
import { getGradePolicy, getGradeVersions, saveDiscounts } from '@/api/settings'

const session = { isHq: true }
vi.mock('@/stores/session', () => ({ useSessionStore: () => session }))
vi.mock('@/api/mode', () => ({ isFake: false }))
vi.mock('@/api/settings', () => ({
  createGradePolicy: vi.fn(),
  getFollowUpRules: vi.fn().mockResolvedValue([]),
  getGradePolicy: vi.fn(),
  getGradeVersions: vi.fn(),
  runPeriodic: vi.fn(),
  saveDiscounts: vi.fn(),
  saveFollowUpRules: vi.fn(),
}))
const route = { query: {} }
vi.mock('vue-router', () => ({ useRoute: () => route, useRouter: () => ({ replace: vi.fn() }) }))

const policy = {
  version: 2,
  appliesFrom: '2026-06-01',
  amountRules: [],
  ticketRules: [],
  gradeCuts: [],
  discounts: [{ grade: 'A', rate: 5 }],
  next: null,
}
const open = async () => {
  const w = mount(SettingsView, { global: { plugins: [ElementPlus] } })
  await flushPromises()
  return w
}
const button = (w, label) => w.findAll('button').find((b) => b.text() === label)

beforeEach(() => {
  vi.clearAllMocks()
  session.isHq = true
  route.query = {}
  getGradePolicy.mockResolvedValue(policy)
  getGradeVersions.mockResolvedValue([{ version: 1, appliesFrom: '2025-06-01' }])
  saveDiscounts.mockResolvedValue(null)
})

describe('설정: 실서버의 등급 기준·할인율', () => {
  it('should_편집_버튼과_지난_버전·정기_산정_없음_when_본사', async () => {
    const w = await open()
    expect(button(w, '새 기준 만들기')).toBeTruthy()
    expect(w.text()).toContain('버전 1 (2025-06-01)')
    expect(w.text()).not.toContain('정기 산정')
  })

  it('should_버전_목록을_부르지_않고_보기만_when_매장_계정', async () => {
    session.isHq = false
    const w = await open()
    expect(getGradeVersions).not.toHaveBeenCalled()
    expect(button(w, '새 기준 만들기')).toBeUndefined()
    expect(w.text()).not.toContain('지난 버전')
  })

  it('should_기준을_다시_불러옴_when_할인율_저장', async () => {
    route.query = { tab: 'discount' }
    const w = await open()
    await button(w, '고치기').trigger('click')
    await button(w, '저장').trigger('click')
    await flushPromises()
    expect(saveDiscounts).toHaveBeenCalledWith([{ grade: 'A', rate: 5 }])
    expect(getGradePolicy).toHaveBeenCalledTimes(2)
  })
})
