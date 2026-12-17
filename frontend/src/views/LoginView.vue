<script setup>
import { reactive, ref } from 'vue'
import { useRouter } from 'vue-router'
import { useSessionStore } from '@/stores/session'
import { menuFor } from '@/config/menus'
import { isPhoneNow } from '@/composables/useIsPhone'
import { loginErrorMessage } from '@/features/auth/loginError'
import { isFake } from '@/api/mode'

/**
 * 로그인 `/login` (05 SCR-10, AUTH-01·03). 실서버는 JWT 로그인, 데모(가짜)는 아이디만 맞으면 들어간다.
 * 데모에는 비밀번호 없이 들어가는 계정 버튼이 있다 (실서버는 가짜 계정이 없어 버튼도 없다).
 * 같은 아이디를 5번 틀리면 10분 잠긴다(429 AUTH_LOGIN_LOCKED, 03 5장).
 */
const router = useRouter()
const session = useSessionStore()
const form = reactive({ loginId: '', password: '' })
const error = ref('')
const loading = ref(false)

const demoRoles = { STORE: '매장 계정', SENIOR: '직원', HQ: '본사' }
const demoAccounts = session.accounts.filter((a) => a.role in demoRoles)
const demoIds = session.accounts.map((a) => a.loginId).join(' · ')

function goFirst() {
  const m = menuFor(session.me.role)
  router.push((isPhoneNow() ? m.firstPhone : m.firstPc).path)
}

function enterDemo(account) {
  session.switchAccount(account.id)
  goFirst()
}

async function login() {
  error.value = ''
  if (!form.loginId.trim() || !form.password) {
    error.value = '아이디와 비밀번호를 입력해 주세요'
    return
  }
  loading.value = true
  try {
    await session.login(form.loginId.trim(), form.password)
  } catch (e) {
    error.value = loginErrorMessage(e)
    return
  } finally {
    loading.value = false
  }
  goFirst()
}
</script>

<template>
  <div class="login">
    <form class="login__card" @submit.prevent="login">
      <h1 class="login__brand">CRM pos</h1>
      <p class="muted">매장 단골 고객관리</p>
      <el-input v-model="form.loginId" size="large" placeholder="아이디" autocomplete="username" />
      <el-input
        v-model="form.password"
        size="large"
        type="password"
        show-password
        placeholder="비밀번호"
        autocomplete="current-password"
      />
      <p v-if="error" class="field-error">{{ error }}</p>
      <el-button type="primary" size="large" native-type="submit" :loading="loading"
        >로그인</el-button
      >
      <template v-if="isFake">
        <div class="login__demo" role="group" aria-label="데모 계정으로 들어가기">
          <p class="login__demo-title">데모 계정으로 들어가기</p>
          <el-button v-for="a in demoAccounts" :key="a.id" @click="enterDemo(a)">
            {{ demoRoles[a.role] }}
          </el-button>
        </div>
        <p class="draft-note">
          데모: 서버 없이 가상 데이터로 보여 줍니다. 아이디 {{ demoIds }}, 비밀번호는 아무 글자나
          넣으면 됩니다.
        </p>
      </template>
    </form>
    <p class="login__version">store-crm · v1.1</p>
  </div>
</template>

<style scoped>
.login {
  min-height: 100vh;
  display: flex;
  flex-direction: column;
  gap: 16px;
  align-items: center;
  justify-content: center;
  background: var(--color-bg);
  padding: 16px;
}
.login__card {
  width: min(380px, 100%);
  display: flex;
  flex-direction: column;
  gap: 12px;
  background: var(--color-surface);
  border: 1px solid var(--color-border);
  border-radius: 12px;
  padding: 32px 24px;
}
.login__brand {
  font-size: var(--font-size-2xl);
}
.login__card .muted {
  margin: 0 0 8px;
}
.login__card .el-button {
  margin-top: 4px;
}
.login__demo {
  display: grid;
  grid-template-columns: repeat(3, 1fr);
  gap: 8px;
  margin-top: 8px;
  padding-top: 12px;
  border-top: 1px solid var(--color-border);
}
.login__demo .el-button + .el-button {
  margin-left: 0;
}
.login__version {
  margin: 0;
  font-size: var(--font-size-sm);
  color: var(--color-text-muted);
}
.login__demo-title {
  grid-column: 1 / -1;
  margin: 0;
  font-size: var(--font-size-sm);
  color: var(--color-text-muted);
}
</style>
