import { describe, expect, it, vi } from 'vitest'
import { mount } from '@vue/test-utils'
import { defineComponent, h, ref } from 'vue'
import { useSaleShortcuts } from './useSaleShortcuts'

describe('판매 기록의 키 (05 1.3)', () => {
  it('should_확인_창_열기_when_고르기_칸이_키를_먹어도_Ctrl+Enter', () => {
    const onRequest = vi.fn()
    const Screen = defineComponent({
      setup() {
        useSaleShortcuts({ confirmOpen: ref(false), onSave: vi.fn(), onRequest })
        // el-select처럼 Enter를 자기가 처리하고 위로 올리지 않는 칸
        return () => h('input', { onKeydown: (e) => e.stopPropagation() })
      },
    })
    const w = mount(Screen, { attachTo: document.body })
    w.find('input').element.dispatchEvent(
      new KeyboardEvent('keydown', { key: 'Enter', ctrlKey: true, bubbles: true }),
    )
    expect(onRequest).toHaveBeenCalledTimes(1)
    w.unmount()
  })
})
