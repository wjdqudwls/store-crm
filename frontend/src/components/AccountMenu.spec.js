import { beforeEach, describe, expect, it, vi } from 'vitest'
import { flushPromises, mount } from '@vue/test-utils'
import ElementPlus, { ElDropdown } from 'element-plus'
import { createPinia, setActivePinia } from 'pinia'
import AccountMenu from './AccountMenu.vue'
import AppLayout from '@/layouts/AppLayout.vue'
import { useSessionStore } from '@/stores/session'

const push = vi.fn()
vi.mock('vue-router', () => ({
  useRouter: () => ({ push }),
  useRoute: () => ({ path: '/today', meta: { title: '오늘 할 일' } }),
}))

const phone = (matches) =>
  vi.stubGlobal('matchMedia', () => ({
    matches,
    addEventListener() {},
    removeEventListener() {},
  }))

let pinia
beforeEach(() => {
  push.mockReset()
  pinia = createPinia()
  setActivePinia(pinia)
  phone(true)
})

describe('폰 위 막대의 계정 메뉴', () => {
  it.each([2, 17, 1])('should_폰_화면에_계정_메뉴가_있음_when_계정_%s', (id) => {
    const session = useSessionStore()
    session.switchAccount(id)
    const w = mount(AppLayout, {
      global: {
        plugins: [pinia, ElementPlus],
        stubs: { RouterLink: true, RouterView: true, DevAccountSwitch: true },
      },
    })
    expect(w.find('header [aria-label="계정 메뉴"]').text()).toContain(session.me.name)
  })

  it('should_로그아웃하고_로그인_화면_when_로그아웃_선택', async () => {
    const session = useSessionStore()
    session.switchAccount(17)
    const w = mount(AccountMenu, {
      props: { label: '이지은' },
      global: { plugins: [pinia, ElementPlus] },
    })
    w.findComponent(ElDropdown).vm.$emit('command', 'logout')
    await flushPromises()
    expect(session.isLoggedIn).toBe(false)
    expect(push).toHaveBeenCalledWith('/login')
  })

  it('should_설정으로_가기_when_설정_선택', async () => {
    const session = useSessionStore()
    session.switchAccount(17)
    const w = mount(AccountMenu, {
      props: { label: '이지은' },
      global: { plugins: [pinia, ElementPlus] },
    })
    w.findComponent(ElDropdown).vm.$emit('command', 'settings')
    await flushPromises()
    expect(push).toHaveBeenCalledWith('/settings')
  })
})
