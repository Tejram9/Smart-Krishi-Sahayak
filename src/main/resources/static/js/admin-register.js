/**
 * Smart Krishi Sahayak - Administrator Access Notice Controller
 * Self-service admin registration is disabled; admins authenticate via Supabase Auth
 * and receive ROLE_ADMIN strictly via server-side administration.
 */
document.addEventListener('DOMContentLoaded', async () => {
  const session = await Auth.ensureSession();
  if (session && Auth.getRole() === 'ROLE_ADMIN') {
    window.location.href = 'admin-dashboard.html';
  }
});
