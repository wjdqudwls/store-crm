import { describe, expect, it, vi } from 'vitest'
import { flushPromises, mount } from '@vue/test-utils'
import { createPinia } from 'pinia'
import ElementPlus, { ElSelect } from 'element-plus'
import ProductPicker from './ProductPicker.vue'

vi.mock('@/api/public', () => ({ getSizes: vi.fn().mockResolvedValue([]) }))
vi.mock('@/api/sales', () => ({
  searchProducts: vi.fn().mockResolvedValue({
    content: [
      {
        id: 2,
        productCode: 'X2',
        name: '니트',
        itemType: 'TOP',
        target: 'WOMEN',
        listPrice: 90000,
        skus: [{ skuId: 5, color: null, size: 'M' }],
      },
    ],
  }),
}))

describe('상품 고르기 (SCR-02)', () => {
  it('should_색상_없이_사이즈를_고를_수_있음_when_색상_없는_상품', async () => {
    const w = mount(ProductPicker, {
      props: { layout: 'row' },
      global: { plugins: [ElementPlus, createPinia()] },
    })
    const input = w.find('input[placeholder="품번 또는 상품명 입력 후 Enter"]')
    await input.setValue('X2')
    await input.trigger('keydown', { key: 'Enter' })
    await flushPromises()
    const [color, size] = w.findAllComponents(ElSelect)
    expect(color.props('disabled')).toBe(true)
    expect(size.props('disabled')).toBe(false)
  })
})
