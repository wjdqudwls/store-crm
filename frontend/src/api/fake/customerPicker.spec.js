import { describe, it, expect, beforeEach, afterEach } from 'vitest'
import { createPinia, setActivePinia } from 'pinia'
import { useSessionStore } from '@/stores/session'
import { customerDetails } from '@/mocks/customerDetail'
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

  it('should_search_by_name_across_stores_when_name_given', async () => {
    useSessionStore().switchAccount(2)
    const res = await searchCustomers('서다')
    expect(names(res)).toEqual(['서다인']) // 다른 매장 고객도 이름으로는 찾는다
  })
})
