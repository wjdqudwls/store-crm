import { describe, it, expect, beforeEach, afterEach } from 'vitest'
import { createPinia, setActivePinia } from 'pinia'
import { useSessionStore } from '@/stores/session'
import { customerDetails } from '@/mocks/customerDetail'
import { customers } from '@/mocks/data'
import { createCustomer, searchCustomers } from './customers'

const names = (res) => res.content.map((c) => c.name)

describe('이름 없이 고객 찾기 (CUS-01, 가짜 API)', () => {
  beforeEach(() => {
    setActivePinia(createPinia())
    // 서다인(1733)은 다른 매장 고객
    customerDetails[1733] = { ...customerDetails[1733], homeStore: { id: 2, name: '홍대점' } }
  })
  afterEach(() => {
    delete customerDetails[1733].homeStore
  })

  it('should_return_own_store_customers_by_last_visit_desc_when_name_empty_and_store_account', async () => {
    useSessionStore().switchAccount(2) // 강남점 · 매장 계정
    const res = await searchCustomers('')
    const dates = res.content.map((c) => c.lastVisitAt)
    expect(dates).toEqual([...dates].sort().reverse())
    expect(res.content.map((c) => c.id)).not.toContain(1733)
    expect(res.totalElements).toBe(res.content.length)
  })

  it('should_return_own_store_customers_when_name_empty_and_employee', async () => {
    useSessionStore().switchAccount(17) // 이지은 · 직원
    const res = await searchCustomers('')
    expect(res.content.map((c) => c.id)).not.toContain(1733)
    expect(res.content.length).toBeGreaterThan(0)
  })

  it('should_return_all_stores_when_name_empty_and_hq', async () => {
    useSessionStore().switchAccount(1) // 최유나 · 본사
    const res = await searchCustomers('')
    expect(res.content.map((c) => c.id)).toContain(1733)
  })

  it('should_put_customers_without_visit_last_when_name_empty', async () => {
    useSessionStore().switchAccount(2)
    await createCustomer({
      name: '새고객',
      phone: '010-0000-9999',
      nationality: 'DOMESTIC',
      agreements: { marketingSms: false, marketingKakao: false },
    })
    const res = await searchCustomers('')
    expect(names(res).at(-1)).toBe('새고객')
    expect(res.content.at(-1).lastVisitAt).toBeNull()
  })

  it('should_page_by_size_when_name_empty', async () => {
    useSessionStore().switchAccount(1)
    const first = await searchCustomers('', 0, 2)
    const second = await searchCustomers('', 1, 2)
    expect(first.content).toHaveLength(2)
    expect(first.page).toBe(0)
    expect(first.totalPages).toBe(Math.ceil(first.totalElements / 2))
    expect(second.page).toBe(1)
    expect(second.content.map((c) => c.id)).not.toContain(first.content[0].id)
  })

  it('should_order_by_id_desc_when_last_visit_is_same', async () => {
    useSessionStore().switchAccount(1)
    const day = '2026-12-01T10:00:00+09:00'
    const a = customers.find((c) => c.id === 1024)
    const b = customers.find((c) => c.id === 1187)
    const saved = [a.lastVisitAt, b.lastVisitAt]
    a.lastVisitAt = day
    b.lastVisitAt = day
    try {
      const ids = (await searchCustomers('')).content.map((c) => c.id)
      expect(ids.indexOf(1187)).toBeLessThan(ids.indexOf(1024)) // 같은 방문일이면 id 큰 쪽이 먼저
    } finally {
      ;[a.lastVisitAt, b.lastVisitAt] = saved
    }
  })

  it('should_return_zero_pages_when_no_customers', async () => {
    useSessionStore().switchAccount(2)
    // 내 매장에 고객이 없으면: 모든 고객을 다른 매장 소속으로 돌려 본다
    const ids = customers.map((c) => c.id)
    const saved = ids.map((id) => customerDetails[id])
    ids.forEach((id) => (customerDetails[id] = { ...customerDetails[id], homeStore: { id: 9 } }))
    try {
      const res = await searchCustomers('')
      expect(res.content).toEqual([])
      expect(res.totalElements).toBe(0)
      expect(res.totalPages).toBe(0)
    } finally {
      ids.forEach((id, i) => {
        if (saved[i] === undefined) delete customerDetails[id]
        else customerDetails[id] = saved[i]
      })
    }
  })

  it('should_search_by_name_across_stores_when_name_given', async () => {
    useSessionStore().switchAccount(2)
    const res = await searchCustomers('서다')
    expect(names(res)).toEqual(['서다인']) // 다른 매장 고객도 이름으로는 찾는다
  })
})
