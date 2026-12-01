import { afterEach, beforeEach, describe, expect, it, vi } from 'vitest'
import { dropPushOnLogout, subscribePush, unsubscribePush } from './push'
import { deletePushSubscription, getPushPublicKey, savePushSubscription } from '@/api/notifications'

vi.mock('@/api/notifications', () => ({
  getPushPublicKey: vi.fn(),
  savePushSubscription: vi.fn(),
  deletePushSubscription: vi.fn(),
}))

const keys = { p256dh: 'p', auth: 'a' }
const fakeSubscription = (endpoint) => ({
  endpoint,
  unsubscribe: vi.fn().mockResolvedValue(true),
  toJSON: () => ({ endpoint, expirationTime: null, keys }),
})

let current
let created
let pushManager

beforeEach(() => {
  vi.resetAllMocks()
  getPushPublicKey.mockResolvedValue({ publicKey: 'KEY' })
  savePushSubscription.mockResolvedValue(null)
  deletePushSubscription.mockResolvedValue(null)
  current = null
  created = fakeSubscription('https://push.example/new')
  pushManager = {
    getSubscription: vi.fn(async () => current),
    subscribe: vi.fn(async () => created),
  }
  const registration = { pushManager }
  vi.stubGlobal('navigator', {
    serviceWorker: {
      getRegistration: vi.fn(async () => registration),
      ready: Promise.resolve(registration),
    },
  })
})
afterEach(() => {
  vi.unstubAllGlobals()
  vi.useRealTimers()
})

describe('웹 푸시 구독', () => {
  it('should_공개키로_구독하고_서버에_저장_when_켜기', async () => {
    await expect(subscribePush()).resolves.toBe('on')
    expect(pushManager.subscribe).toHaveBeenCalledWith({
      userVisibleOnly: true,
      applicationServerKey: 'KEY',
    })
    expect(savePushSubscription).toHaveBeenCalledWith({ endpoint: created.endpoint, keys })
  })

  it('should_구독하지_않음_when_서버에_키가_없음', async () => {
    getPushPublicKey.mockResolvedValue({ publicKey: null })
    await expect(subscribePush()).resolves.toBe('no-key')
    expect(pushManager.subscribe).not.toHaveBeenCalled()
  })

  it('should_브라우저_구독을_되돌림_when_서버_저장_실패', async () => {
    savePushSubscription.mockRejectedValue(new Error('500'))
    await expect(subscribePush()).rejects.toThrow('500')
    expect(created.unsubscribe).toHaveBeenCalled()
  })

  it('should_서버와_브라우저에서_지움_when_끄기', async () => {
    current = fakeSubscription('https://push.example/old')
    await unsubscribePush()
    expect(deletePushSubscription).toHaveBeenCalledWith('https://push.example/old')
    expect(current.unsubscribe).toHaveBeenCalled()
  })

  it('should_브라우저_구독을_남김_when_끄기에서_서버_삭제_실패', async () => {
    current = fakeSubscription('https://push.example/old')
    deletePushSubscription.mockRejectedValue(new Error('500'))
    await expect(unsubscribePush()).rejects.toThrow('500')
    expect(current.unsubscribe).not.toHaveBeenCalled()
  })

  it('should_그래도_브라우저_구독은_지움_when_로그아웃에서_서버_삭제_실패', async () => {
    current = fakeSubscription('https://push.example/old')
    deletePushSubscription.mockRejectedValue(new Error('403'))
    await dropPushOnLogout()
    expect(current.unsubscribe).toHaveBeenCalled()
  })

  it('should_3초만_기다림_when_로그아웃에서_서버가_응답_없음', async () => {
    vi.useFakeTimers()
    current = fakeSubscription('https://push.example/old')
    deletePushSubscription.mockReturnValue(new Promise(() => {}))
    const done = dropPushOnLogout()
    await vi.advanceTimersByTimeAsync(3000)
    await done
    expect(current.unsubscribe).toHaveBeenCalled()
  })

  it('should_아무것도_안_함_when_로그아웃에_구독이_없거나_지원_안_함', async () => {
    await dropPushOnLogout()
    vi.stubGlobal('navigator', {})
    await dropPushOnLogout()
    expect(deletePushSubscription).not.toHaveBeenCalled()
  })
})
