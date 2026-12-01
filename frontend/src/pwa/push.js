/**
 * 이 브라우저의 웹 푸시 구독 (CAL-08, ADR-035·041). 실서버 화면에서만 부른다.
 * 공개키 → 브라우저 구독 → 서버 저장 순서이고, 구독 값은 브라우저 저장소에 따로 두지 않는다.
 */
import { deletePushSubscription, getPushPublicKey, savePushSubscription } from '@/api/notifications'

const LOGOUT_WAIT_MS = 3000

export const pushSupported = () =>
  !!(navigator.serviceWorker && window.PushManager && window.Notification)

const getRegistration = async () => (await navigator.serviceWorker?.getRegistration()) ?? null

export async function currentSubscription() {
  const registration = await getRegistration()
  return (await registration?.pushManager?.getSubscription()) ?? null
}

/** 켜기. 'on' 또는 서버에 키가 없으면 'no-key' */
export async function subscribePush() {
  const { publicKey } = await getPushPublicKey()
  if (!publicKey) return 'no-key'
  // 서비스 워커 등록에 실패한 상태면 ready가 끝나지 않으므로 먼저 확인한다
  if (!(await getRegistration())) throw new Error('service worker not registered')
  const registration = await navigator.serviceWorker.ready
  // 남아 있던 구독(다른 계정·이전 키)은 버리고 새로 만든다
  await (await registration.pushManager.getSubscription())?.unsubscribe()
  const subscription = await registration.pushManager.subscribe({
    userVisibleOnly: true,
    applicationServerKey: publicKey,
  })
  const { endpoint, keys } = subscription.toJSON()
  try {
    await savePushSubscription({ endpoint, keys })
  } catch (e) {
    await subscription.unsubscribe()
    throw e
  }
  return 'on'
}

/** 끄기. 서버에서 못 지우면 브라우저 구독도 그대로 두고 오류를 알린다 */
export async function unsubscribePush() {
  const subscription = await currentSubscription()
  if (!subscription) return
  await deletePushSubscription(subscription.endpoint)
  await subscription.unsubscribe()
}

/**
 * 로그아웃 직전에 부른다: 로그아웃한 폰에 고객 이름이 든 알림이 오지 않게 구독을 지운다.
 * 토큰이 있을 때 불러야 하고, 실패하거나 늦어도 로그아웃은 막지 않는다.
 * 서버에서 못 지운 구독은 브라우저 구독이 없어졌으므로 다음 전송 때 410으로 서버가 지운다.
 */
export async function dropPushOnLogout() {
  try {
    const subscription = await currentSubscription()
    if (!subscription) return
    await Promise.race([
      deletePushSubscription(subscription.endpoint).catch(() => {}),
      new Promise((resolve) => setTimeout(resolve, LOGOUT_WAIT_MS)),
    ])
    await subscription.unsubscribe()
  } catch {
    // 로그아웃은 계속한다
  }
}
