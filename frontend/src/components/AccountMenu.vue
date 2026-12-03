<script setup>
import { computed } from 'vue'
import { useRouter } from 'vue-router'
import { useSessionStore } from '@/stores/session'
import { dropPushOnLogout } from '@/pwa/push'

/**
 * 위 막대의 계정 메뉴 (05 1.2): PC와 폰이 같이 쓴다. 알림 설정은 직원만, 비밀번호 바꾸기는 개인 계정(직원·본사)만,
 * 로그아웃은 모두. 키오스크 화면은 레이아웃 밖이라 이 메뉴가 없다 (REG-02).
 */
defineProps({ label: { type: String, required: true } })

const session = useSessionStore()
const router = useRouter()
const isEmployee = computed(() => !['STORE', 'HQ', 'KIOSK'].includes(session.me.role))

async function onAccount(cmd) {
  if (cmd === 'password') router.push('/me/password')
  else if (cmd === 'notify') router.push('/me/notifications')
  else if (cmd === 'logout') {
    await dropPushOnLogout()
    session.logout()
    router.push('/login')
  }
}
</script>

<template>
  <el-dropdown trigger="click" @command="onAccount">
    <button type="button" class="account" aria-label="계정 메뉴">{{ label }} ▾</button>
    <template #dropdown>
      <el-dropdown-menu>
        <el-dropdown-item v-if="isEmployee" command="notify">알림 설정</el-dropdown-item>
        <el-dropdown-item v-if="isEmployee || session.isHq" command="password">
          비밀번호 바꾸기
        </el-dropdown-item>
        <el-dropdown-item command="logout">로그아웃</el-dropdown-item>
      </el-dropdown-menu>
    </template>
  </el-dropdown>
</template>

<style scoped>
.account {
  font: inherit;
  font-size: var(--font-size-sm);
  font-weight: var(--font-weight-medium);
  white-space: nowrap;
  color: var(--color-topbar-text);
  background: none;
  border: 0;
  padding: 4px 0;
  min-height: var(--touch-min);
  cursor: pointer;
}
</style>
