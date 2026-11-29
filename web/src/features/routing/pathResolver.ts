export const resolveIsAdminPath = (): boolean =>
  /^\/admin(?:\/|$)/.test(window.location.pathname) ||
  /^#\/admin(?:[/?]|$)/.test(window.location.hash)
