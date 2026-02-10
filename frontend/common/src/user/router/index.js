import { createRouter, createWebHistory } from "vue-router";
import UploadView from "../views/UploadView.vue";
import ResultsView from "../views/ResultsView.vue";
import LoginView from "../views/LoginView.vue";
import SignupView from "../views/SignupView.vue";
import ReviewView from "../views/ReviewView.vue";
import ReportView from "../views/ReportView.vue";
import UserView from "../views/UserView.vue";

const routes = [
  {
    path: "/",
    name: "home",
    component: LoginView,
    meta: { requiresAuth: false, hideTopBar: true },
  },
  {
    path: "/upload",
    name: "upload",
    component: UploadView,
    meta: { requiresAuth: true },
  },
  {
    path: "/review",
    name: "review",
    component: ReviewView,
    meta: { requiresAuth: true },
  },
  {
    path: "/results",
    name: "results",
    component: ResultsView,
    meta: { requiresAuth: true },
  },
  {
    path: "/report",
    name: "report",
    component: ReportView,
    meta: { requiresAuth: true },
  },
  {
    path: "/login",
    name: "login",
    component: LoginView,
    meta: { requiresAuth: false, hideTopBar: true },
  },
  {
    path: "/signup",
    name: "signup",
    component: SignupView,
    meta: { requiresAuth: false, hideTopBar: true },
  },
  {
    path: "/user",
    name: "user",
    component: UserView,
    meta: { requiresAuth: true },
  },
];

export const router = createRouter({
  history: createWebHistory(),
  routes,
});

router.beforeEach((to, from, next) => {
  const token = localStorage.getItem("token");
  const role = (localStorage.getItem("role") || "").toUpperCase();
  const isAdmin = role.includes("ADMIN");
  const requiresAuth = to.matched.some((record) => record.meta.requiresAuth);
  const projectId = sessionStorage.getItem("currentProjectId");
  const pipelineId = sessionStorage.getItem("currentPipelineId");
  const reportId = sessionStorage.getItem("currentReportId");
  const finalReportId = sessionStorage.getItem("currentFinalReportId");
  const labelJobId = sessionStorage.getItem("currentLabelJobId");

  const fallbackRoute = () => {
    if (finalReportId || reportId || labelJobId) return "/report";
    if (pipelineId) return "/results";
    if (projectId) return "/review";
    return "/upload";
  };

  if (requiresAuth && !token) {
    next("/login");
  } else if ((to.name === "login" || to.name === "home") && token) {
    if (isAdmin) {
      window.location.href = "/admin/";
      return;
    }
    next("/upload");
  } else if (to.path === "/review" && !projectId) {
    next("/upload");
  } else if (to.path === "/results" && !(projectId && pipelineId)) {
    next(fallbackRoute());
  } else if (to.path === "/report" && !(finalReportId || reportId || labelJobId)) {
    next(fallbackRoute());
  } else {
    next();
  }
});
