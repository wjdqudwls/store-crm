import { beforeEach, describe, expect, it, vi } from 'vitest'
import { flushPromises, mount } from '@vue/test-utils'
import ElementPlus from 'element-plus'
import SettingsView from './SettingsView.vue'
import { getGradePolicy, getGradeVersions, saveDiscounts } from '@/api/settings'

const session = { isHq: true, isStore: false }
vi.mock('@/stores/session', () => ({ useSessionStore: () => session }))
vi.mock('@/api/mode', () => ({ isFake: false }))
// 내 계정·알림 설정 탭은 각자 테스트가 있다. 여기서는 탭이 보이는지만 본다
vi.mock('@/components/settings/AccountPanel.vue', async () => {
  const { h } = await import('vue')
  return { default: { render: () => h('div', '내 계정 패널') } }
})
vi.mock('@/components/settings/NotifyPanel.vue', async () => {
  const { h } = await import('vue')
  return { default: { render: () => h('div', '알림 설정 패널') } }
})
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
  session.isStore = false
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
    session.isStore = true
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

describe('설정: 역할마다 탭으로 모음', () => {
  const tabLabels = (w) => w.findAll('[role="tab"]').map((t) => t.text())

  it('should_등급기준·할인율·후속연락·내계정_when_본사', async () => {
    const w = await open()
    expect(tabLabels(w)).toEqual(['등급 기준', '할인율', '후속 연락', '내 계정'])
  })

  it('should_기준만_보기_when_매장_계정_내계정_탭_없음', async () => {
    session.isHq = false
    session.isStore = true
    const w = await open()
    expect(tabLabels(w)).toEqual(['등급 기준', '할인율', '후속 연락'])
  })

  it('should_내계정_탭을_보임_when_본사가_tab=account', async () => {
    route.query = { tab: 'account' }
    const w = await open()
    expect(w.text()).toContain('내 계정 패널')
  })

  it('should_내계정·알림설정만_보이고_등급_API를_안_부름_when_직원', async () => {
    session.isHq = false
    session.isStore = false
    const w = await open()
    expect(tabLabels(w)).toEqual(['내 계정', '알림 설정'])
    expect(w.text()).toContain('내 계정 패널')
    expect(getGradePolicy).not.toHaveBeenCalled()
  })

  it('should_알림설정_패널_when_직원이_tab=notify', async () => {
    session.isHq = false
    session.isStore = false
    route.query = { tab: 'notify' }
    const w = await open()
    expect(w.text()).toContain('알림 설정 패널')
  })

  it('should_첫_탭으로_when_역할에_없는_탭을_요청', async () => {
    session.isHq = false
    session.isStore = true
    route.query = { tab: 'account' } // 매장 계정은 내 계정이 없다
    const w = await open()
    expect(w.text()).not.toContain('내 계정 패널')
    expect(w.text()).toContain('버전 2')
  })
})
