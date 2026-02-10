<template>
  <div class="auth-wrap">
    <div class="auth-left">
      <video
          ref="authVideo"
          class="auth-video"
          :src="videoSrc"
          autoplay
          muted
          playsinline
          @ended="onVideoEnded"
        >
        브라우저가 동영상을 지원하지 않습니다.
      </video>
    </div>

    <div class="auth-panel">
      <div class="auth-card">
        <h2 class="auth-title">로그인</h2>
        <form class="auth-form" @submit.prevent="handleLogin">
          <div class="auth-field">
            <label for="email">이메일</label>
            <input
              id="email"
              v-model="email"
              type="email"
              placeholder="이메일을 입력하세요"
              required
            />
          </div>
          <div class="auth-field">
            <label for="password">비밀번호</label>
            <input
              id="password"
              v-model="password"
              type="password"
              placeholder="비밀번호를 입력하세요"
              required
            />
          </div>
          <div
            v-if="errorMessage"
            style="color: red; font-size: 14px; margin-bottom: 10px"
          >
            {{ errorMessage }}
          </div>
          <div class="auth-actions auth-actions-row">
            <span class="signup-link" @click="goSignup">회원가입</span>
            <button type="submit" class="primary-btn" :disabled="loading">
              {{ loading ? "로그인 중..." : "로그인" }}
            </button>
          </div>
        </form>
      </div>
    </div>
  </div>
</template>

<script setup>
import { ref } from "vue";
import { useRouter } from "vue-router";
import { authAPI, userAPI } from "../services/api";

const router = useRouter();

const email = ref("");
const password = ref("");
const loading = ref(false);
const errorMessage = ref("");

// video ping-pong
const authVideo = ref(null);
const forwardSrc = "/칠성사이다 회전.mp4";
const reverseSrc = "/칠성사이다 회전.reversed.mp4";
const isForward = ref(true);
const videoSrc = ref(forwardSrc);

const onVideoEnded = () => {
  isForward.value = !isForward.value;
  videoSrc.value = isForward.value ? forwardSrc : reverseSrc;

  requestAnimationFrame(() => {
    if (!authVideo.value) return;
    authVideo.value.currentTime = 0;
    authVideo.value.play();
  });
};

const handleLogin = async () => {
  loading.value = true;
  errorMessage.value = "";

  try {
    const response = await authAPI.login(email.value, password.value);

    if (response.success) {
      localStorage.setItem("token", response.data.accessToken);
      localStorage.setItem("userId", response.data.userId);
      localStorage.setItem("username", response.data.username);

      let isAdmin = false;
      try {
        const profile = await userAPI.getCurrentUser();
        const userData = profile?.data ?? profile;
        const roleCandidates = [];

        if (userData?.role) roleCandidates.push(userData.role);
        if (userData?.userRole) roleCandidates.push(userData.userRole);
        if (userData?.roleName) roleCandidates.push(userData.roleName);
        if (Array.isArray(userData?.roles)) roleCandidates.push(...userData.roles);
        else if (userData?.roles) roleCandidates.push(userData.roles);
        if (Array.isArray(userData?.authorities)) roleCandidates.push(...userData.authorities);

        const normalizedRoles = roleCandidates
          .filter(Boolean)
          .map((r) => String(r).toUpperCase());

        if (normalizedRoles.length > 0) {
          localStorage.setItem("role", roleCandidates[0]);
        }

        isAdmin = normalizedRoles.some((role) => role.includes("ADMIN"));
      } catch (err) {
        console.warn("Failed to check user role after login:", err);
      }

      if (isAdmin) {
        window.location.href = "/admin/";
        return;
      }

      router.push("/upload");
    } else {
      errorMessage.value = response.message || "로그인에 실패했습니다.";
    }
  } catch (error) {
    errorMessage.value =
      error.response?.data?.message || "로그인 중 오류가 발생했습니다.";
  } finally {
    loading.value = false;
  }
};

const goSignup = () => {
  router.push("/signup");
};
</script>