// 웹 푸시용 서비스 워커 (CAL-08, ADR-035).
// fetch를 가로채지 않는다: 화면·고객 데이터를 브라우저에 저장하지 않는다 (NFR-04c).
const DEFAULT_BODY = '새 알림이 있어요'
const INBOX = '/notifications'

self.addEventListener('install', () => self.skipWaiting())
self.addEventListener('activate', (event) => event.waitUntil(self.clients.claim()))

/** 서버가 보낸 본문: 글자 그대로이거나 { message | body } */
function bodyOf(data) {
  if (!data) return DEFAULT_BODY
  try {
    const json = data.json()
    return json.message || json.body || DEFAULT_BODY
  } catch {
    return data.text() || DEFAULT_BODY
  }
}

self.addEventListener('push', (event) => {
  event.waitUntil(
    self.registration.showNotification('CRM pos', {
      body: bodyOf(event.data),
      icon: 'icons/icon-192.png',
      data: { path: INBOX },
    }),
  )
})

// 알림을 누르면 알림함으로. 열린 창이 있으면 새로 읽지 않고 앱 안에서 옮긴다
self.addEventListener('notificationclick', (event) => {
  event.notification.close()
  const path = event.notification.data?.path ?? INBOX
  event.waitUntil(
    self.clients.matchAll({ type: 'window', includeUncontrolled: true }).then(async (windows) => {
      const open = windows[0]
      if (!open) return self.clients.openWindow(new URL(`.${path}`, self.registration.scope).href)
      await open.focus()
      open.postMessage({ type: 'OPEN', path })
    }),
  )
})
