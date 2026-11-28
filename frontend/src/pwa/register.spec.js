import { afterEach, describe, expect, it, vi } from 'vitest'
import { registerServiceWorker } from './register'

describe('서비스 워커 등록', () => {
  afterEach(() => vi.unstubAllGlobals())

  const stub = () => {
    const listeners = {}
    const serviceWorker = {
      register: vi.fn().mockResolvedValue(),
      addEventListener: (type, fn) => (listeners[type] = fn),
    }
    vi.stubGlobal('navigator', { serviceWorker })
    return { serviceWorker, listeners }
  }

  it('should_sw를_등록하고_알림에서_온_이동을_따름_when_실서버', () => {
    const { serviceWorker, listeners } = stub()
    const router = { push: vi.fn() }
    registerServiceWorker(router, { fake: false, base: '/' })
    expect(serviceWorker.register).toHaveBeenCalledWith('/sw.js')
    listeners.message({ data: { type: 'OPEN', path: '/notifications' } })
    expect(router.push).toHaveBeenCalledWith('/notifications')
  })

  it('should_등록하지_않음_when_데모_또는_지원하지_않는_브라우저', () => {
    const { serviceWorker } = stub()
    registerServiceWorker({}, { fake: true, base: '/' })
    expect(serviceWorker.register).not.toHaveBeenCalled()
    vi.stubGlobal('navigator', {})
    expect(() => registerServiceWorker({}, { fake: false, base: '/' })).not.toThrow()
  })
})
