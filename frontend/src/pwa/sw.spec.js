import { readFileSync } from 'node:fs'
import { describe, expect, it, vi } from 'vitest'

// public/sw.js를 가짜 self에 올려 푸시·알림 누르기를 확인한다 (CAL-08, ADR-035)
const code = readFileSync('public/sw.js', 'utf8')

function load({ windows = [] } = {}) {
  const handlers = {}
  const self = {
    addEventListener: (type, fn) => (handlers[type] = fn),
    skipWaiting: vi.fn(),
    registration: { scope: 'https://crm.test/', showNotification: vi.fn().mockResolvedValue() },
    clients: {
      claim: vi.fn(),
      matchAll: vi.fn().mockResolvedValue(windows),
      openWindow: vi.fn().mockResolvedValue(),
    },
  }
  new Function('self', code)(self)
  const fire = async (type, event) => {
    let done
    handlers[type]({ ...event, waitUntil: (p) => (done = p) })
    await done
  }
  return { self, fire }
}
const data = (raw) => ({ text: () => raw, json: () => JSON.parse(raw) })

describe('서비스 워커: 푸시 알림', () => {
  it('should_문구를_알림으로_보임_when_글자만_온_푸시', async () => {
    const { self, fire } = load()
    await fire('push', { data: data('내일 고객님이 방문할 예정이에요.') })
    expect(self.registration.showNotification).toHaveBeenCalledWith(
      'CRM pos',
      expect.objectContaining({
        body: '내일 고객님이 방문할 예정이에요.',
        data: { path: '/notifications' },
      }),
    )
  })

  it('should_message를_본문으로_when_JSON_푸시', async () => {
    const { self, fire } = load()
    await fire('push', { data: data('{"message":"새 메모가 있어요."}') })
    expect(self.registration.showNotification.mock.calls[0][1].body).toBe('새 메모가 있어요.')
  })

  it('should_기본_문구_when_본문이_없는_푸시', async () => {
    const { self, fire } = load()
    await fire('push', {})
    expect(self.registration.showNotification.mock.calls[0][1].body).toBe('새 알림이 있어요')
  })

  const click = { notification: { close: vi.fn(), data: { path: '/notifications' } } }

  it('should_열린_창을_앞으로_하고_이동을_알림_when_앱이_열려_있음', async () => {
    const win = { focus: vi.fn().mockResolvedValue(), postMessage: vi.fn() }
    const { self, fire } = load({ windows: [win] })
    await fire('notificationclick', click)
    expect(win.focus).toHaveBeenCalled()
    expect(win.postMessage).toHaveBeenCalledWith({ type: 'OPEN', path: '/notifications' })
    expect(self.clients.openWindow).not.toHaveBeenCalled()
  })

  it('should_알림함_새_창_when_앱이_닫혀_있음', async () => {
    const { self, fire } = load()
    await fire('notificationclick', click)
    expect(self.clients.openWindow).toHaveBeenCalledWith('https://crm.test/notifications')
  })
})
