import { afterEach, beforeEach, describe, expect, it, vi } from 'vitest'
import { mount } from '@vue/test-utils'
import { createPinia, setActivePinia } from 'pinia'
import ElementPlus from 'element-plus'
import router from './index'
import LoginView from '@/views/LoginView.vue'
import { useSessionStore } from '@/stores/session'

// 라우터는 처음 붙은 앱의 pinia를 계속 쓰므로 파일 전체에서 하나만 쓴다
const pinia = createPinia()
const saved = new Map()

beforeEach(async () => {
  saved.clear()
  vi.stubGlobal('localStorage', {
    getItem: (k) => saved.get(k) ?? null,
    setItem: (k, v) => saved.set(k, String(v)),
    removeItem: (k) => saved.delete(k),
  })
  // jsdom에는 matchMedia가 없다 (PC 화면으로 본다)
  vi.stubGlobal('matchMedia', () => ({
    matches: false,
    addEventListener() {},
    removeEventListener() {},
  }))
  setActivePinia(pinia)
  useSessionStore().logout()
  await router.push('/login')
})
afterEach(() => vi.unstubAllGlobals())

const demoButton = async (label) => {
  const w = mount(LoginView, { global: { plugins: [pinia, router, ElementPlus] } })
  await w
    .findAll('.login__demo button')
    .find((b) => b.text() === label)
    .trigger('click')
  return w
}

describe('데모(가짜)도 로그인 먼저', () => {
  it.each(['/', '/sales/new', '/customers/1024', '/hq/stores', '/kiosk', '/no-such'])(
    'should_로그인_화면_when_로그인_전에_%s',
    async (path) => {
      await router.push(path)
      expect(router.currentRoute.value.path).toBe('/login')
    },
  )

  it('should_QR_공개_등록은_그대로_when_로그인_전', async () => {
    await router.push('/join')
    expect(router.currentRoute.value.path).toBe('/join')
  })

  it.each([
    ['매장 계정', 'STORE', '/sales/new'],
    ['직원', 'SENIOR', '/today'],
    ['본사', 'HQ', '/hq/stores'],
  ])('should_첫_화면_when_데모_버튼_%s', async (label, role, first) => {
    await demoButton(label)
    await vi.waitFor(() => expect(router.currentRoute.value.path).toBe(first))
    expect(useSessionStore().me.role).toBe(role)
  })

  it('should_첫_화면으로_when_로그인한_뒤_/login', async () => {
    await demoButton('본사')
    await vi.waitFor(() => expect(router.currentRoute.value.path).toBe('/hq/stores'))
    await router.push('/login')
    expect(router.currentRoute.value.path).toBe('/hq/stores')
  })

  it('should_새로고침_뒤_로그인_유지·로그아웃하면_지움', () => {
    useSessionStore().switchAccount(17)
    expect(saved.get('crm.refresh')).toBe('demo:17')
    useSessionStore().logout()
    expect(saved.size).toBe(0)
    expect(useSessionStore().isLoggedIn).toBe(false)
  })

  it('should_저장된_데모_계정으로_되살림_when_restore(새로고침)', async () => {
    saved.set('crm.refresh', 'demo:1')
    setActivePinia(createPinia())
    const session = useSessionStore()
    await session.restore()
    expect(session.me.role).toBe('HQ')
  })

  it('should_키오스크는_남기지_않음_when_새로고침', () => {
    useSessionStore().switchAccount(3)
    expect(saved.size).toBe(0)
  })
})
