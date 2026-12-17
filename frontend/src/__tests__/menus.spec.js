import { describe, it, expect } from 'vitest'
import { menuFor, allowedPaths, accountLabel } from '@/config/menus'
import { fakeAccounts } from '@/mocks/accounts'

const [store, senior, hq] = fakeAccounts

describe('계정별 메뉴 (05 1.2)', () => {
  it('매장 계정은 PC면 판매 기록, 폰이면 오늘 할 일이 첫 화면이다', () => {
    const m = menuFor('STORE')
    expect(m.firstPc.path).toBe('/sales/new')
    expect(m.firstPhone.path).toBe('/today')
  })

  it('직원 직급은 모두 같은 메뉴다', () => {
    expect(menuFor('MANAGER')).toBe(menuFor('STAFF'))
    expect(menuFor('SENIOR').pc.map((x) => x.label)).toEqual([
      '오늘 할 일',
      '콜리스트',
      '고객',
      '알림함',
      '설정',
    ])
  })

  it('역할마다 메뉴에 설정이 한 곳 있다 (옛 기준 보기·비밀번호·알림 설정은 설정의 탭)', () => {
    for (const role of ['STORE', 'SENIOR', 'HQ']) {
      const m = menuFor(role)
      const all = [...m.pc, ...m.phoneTabs, ...m.phoneMore, ...m.extra]
      expect(all.filter((x) => x.path === '/settings')).toHaveLength(2) // PC 메뉴 + (폰 더보기 또는 계정 메뉴)
      expect(all.map((x) => x.label)).not.toContain('기준 보기')
      expect(m.pc.some((x) => x.label === '설정')).toBe(true)
    }
    expect(menuFor('KIOSK').pc).toEqual([])
  })

  it('폰에서 매장 계정·본사는 더보기, 직원은 위 막대 계정 메뉴에서 설정을 연다', () => {
    expect(menuFor('STORE').phoneMore.map((x) => x.label)).toContain('설정')
    expect(menuFor('HQ').phoneMore.map((x) => x.label)).toContain('설정')
    expect(menuFor('SENIOR').phoneMore).toEqual([])
    expect(menuFor('SENIOR').extra.map((x) => x.path)).toContain('/settings')
  })

  it('설정은 키오스크를 뺀 모든 계정이 들어간다', () => {
    for (const role of ['STORE', 'SENIOR', 'HQ'])
      expect(allowedPaths(role).has('/settings')).toBe(true)
    expect(allowedPaths('KIOSK').has('/settings')).toBe(false)
  })

  it('폰 아래 탭은 더보기를 합쳐 4개를 넘지 않는다', () => {
    for (const role of ['STORE', 'SENIOR', 'HQ']) {
      const m = menuFor(role)
      const count = m.phoneTabs.length + (m.phoneMore.length ? 1 : 0)
      expect(count).toBeLessThanOrEqual(4)
    }
  })

  it('판매 기록은 매장 계정만 들어갈 수 있다', () => {
    expect(allowedPaths('STORE').has('/sales/new')).toBe(true)
    expect(allowedPaths('SENIOR').has('/sales/new')).toBe(false)
    expect(allowedPaths('HQ').has('/sales/new')).toBe(false)
  })

  it('키오스크는 등록 화면 밖으로 나갈 수 없다 (REG-02)', () => {
    expect([...allowedPaths('KIOSK')]).toEqual(['/kiosk'])
    expect(menuFor('KIOSK').firstPc.path).toBe('/kiosk')
  })

  it('위 막대에 계정 이름과 역할을 보여준다 (AUTH-03)', () => {
    expect(accountLabel(store)).toBe('강남점 · 매장 계정')
    expect(accountLabel(senior)).toBe('이지은 · 시니어')
    expect(accountLabel(hq)).toBe('최유나 · 본사')
  })
})

describe('참고 화면은 실서버에서 뺀다 (sessions D2)', () => {
  it('키오스크는 서버가 있어(B1-4) 실서버 빌드에서도 KIOSK 계정의 허용 경로다', () => {
    expect(allowedPaths('KIOSK', true).has('/kiosk')).toBe(true)
    expect(allowedPaths('KIOSK', false).has('/kiosk')).toBe(true)
  })

  it('참고 화면이 아닌 화면은 그대로다', () => {
    expect(allowedPaths('STORE', false).has('/sales/new')).toBe(true)
    expect(allowedPaths('SENIOR', false).has('/notifications')).toBe(true) // 알림함은 실제 기능 (D3)
  })
})
