import { beforeEach, describe, expect, it, vi } from 'vitest'
import { flushPromises, mount } from '@vue/test-utils'
import ElementPlus from 'element-plus'
import CustomerSearch from './CustomerSearch.vue'

const searchCustomers = vi.fn()
vi.mock('@/api/customers', () => ({ searchCustomers: (...a) => searchCustomers(...a) }))

const row = (id, name) => ({
  id,
  name,
  phoneMasked: '****-0000',
  grade: 'B',
  lastVisitAt: '2026-11-08T16:20:00+09:00',
  staffName: '이지은',
})
const pageOf = (content, page, totalPages, totalElements) => ({
  content,
  page,
  size: 20,
  totalElements,
  totalPages,
})

async function mountSearch() {
  const w = mount(CustomerSearch, { global: { plugins: [ElementPlus] }, attachTo: document.body })
  await flushPromises()
  return w
}
const rows = () => [...document.querySelectorAll('.picker__row')]
const pressEnter = async (w) => {
  await w.find('input').trigger('keydown.enter')
  await flushPromises()
}

describe('고객 찾기: 이름 없이 찾으면 내 매장 고객 목록 (CUS-01)', () => {
  beforeEach(() => {
    searchCustomers.mockReset()
    document.body.innerHTML = ''
  })

  it('should_open_list_dialog_when_enter_with_empty_name', async () => {
    searchCustomers.mockResolvedValue(pageOf([row(1, '김하늘'), row(2, '오세진')], 0, 1, 2))
    const w = await mountSearch()
    await pressEnter(w)
    expect(searchCustomers).toHaveBeenCalledWith('', 0)
    expect(rows().map((r) => r.querySelector('.picker__name').textContent)).toEqual([
      '김하늘',
      '오세진',
    ])
    w.unmount()
  })

  it('should_emit_select_and_close_when_row_clicked', async () => {
    searchCustomers.mockResolvedValue(pageOf([row(1, '김하늘')], 0, 1, 1))
    const w = await mountSearch()
    await pressEnter(w)
    rows()[0].click()
    await flushPromises()
    expect(w.emitted('select')[0][0]).toMatchObject({ id: 1, name: '김하늘' })
    w.unmount()
  })

  it('should_append_next_page_when_more_clicked', async () => {
    searchCustomers
      .mockResolvedValueOnce(pageOf([row(1, '김하늘')], 0, 2, 2))
      .mockResolvedValueOnce(pageOf([row(2, '오세진')], 1, 2, 2))
    const w = await mountSearch()
    await pressEnter(w)
    const more = [...document.querySelectorAll('.el-dialog button')].find(
      (b) => b.textContent.trim() === '더보기',
    )
    more.click()
    await flushPromises()
    expect(searchCustomers).toHaveBeenLastCalledWith('', 1)
    expect(rows()).toHaveLength(2)
    expect(
      [...document.querySelectorAll('.el-dialog button')].some(
        (b) => b.textContent.trim() === '더보기',
      ),
    ).toBe(false)
    w.unmount()
  })

  it('should_not_open_dialog_when_name_given', async () => {
    searchCustomers.mockResolvedValue(pageOf([row(1, '김하늘')], 0, 1, 1))
    const w = await mountSearch()
    await w.find('input').setValue('김')
    await pressEnter(w)
    expect(searchCustomers).toHaveBeenCalledWith('김')
    expect(rows()).toHaveLength(0)
    expect(w.find('.customer-search__item').exists()).toBe(true)
    w.unmount()
  })
})
