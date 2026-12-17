import { afterEach, beforeEach, describe, expect, it, vi } from 'vitest'
import { createPinia, setActivePinia } from 'pinia'
import router from './index'
import { useSessionStore } from '@/stores/session'

// 라우터는 처음 붙은 앱의 pinia를 계속 쓰므로 파일 전체에서 하나만 쓴다
const pinia = createPinia()
const saved = new Map()

beforeEach(() => {
  saved.clear()
  vi.stubGlobal('localStorage', {
    getItem: (k) => saved.get(k) ?? null,
    setItem: (k, v) => saved.set(k, String(v)),
    removeItem: (k) => saved.delete(k),
  })
  vi.stubGlobal('matchMedia', () => ({
    matches: false,
    addEventListener() {},
    removeEventListener() {},
  }))
  setActivePinia(pinia)
})
afterEach(() => vi.unstubAllGlobals())

const goAs = async (accountId, path) => {
  useSessionStore().switchAccount(accountId)
  await router.push(path)
  const { path: now, query } = router.currentRoute.value
  return { path: now, tab: query.tab }
}

describe('옛 설정 주소는 설정 화면의 탭으로 열린다', () => {
  it('should_설정_등급탭_when_본사가_settings_grade', async () => {
    expect(await goAs(1, '/settings/grade')).toEqual({ path: '/settings', tab: undefined })
  })

  it('should_탭을_유지_when_settings_grade에_tab이_있음', async () => {
    expect(await goAs(1, '/settings/grade?tab=discount')).toEqual({
      path: '/settings',
      tab: 'discount',
    })
  })

  it('should_설정_등급탭_when_매장_계정이_settings_grade', async () => {
    expect((await goAs(2, '/settings/grade')).path).toBe('/settings')
  })

  it.each([
    [17, '직원'],
    [1, '본사'],
  ])('should_내계정_탭_when_%s_me_password', async (id) => {
    expect(await goAs(id, '/me/password')).toEqual({ path: '/settings', tab: 'account' })
  })

  it('should_알림설정_탭_when_직원이_me_notifications', async () => {
    expect(await goAs(17, '/me/notifications')).toEqual({ path: '/settings', tab: 'notify' })
  })

  it('should_첫_화면으로_when_키오스크가_settings', async () => {
    expect((await goAs(3, '/settings')).path).toBe('/kiosk')
  })
})
