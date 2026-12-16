/**
 * Smart Krishi Sahayak - Password Recovery Controller (Supabase Auth)
 */
document.addEventListener('DOMContentLoaded', async () => {
  const step1Container = document.getElementById('step1Container');
  const step2Container = document.getElementById('step2Container');
  const forgotPasswordForm = document.getElementById('forgotPasswordForm');
  const resetPasswordForm = document.getElementById('resetPasswordForm');
  const alertBannerStep1 = document.getElementById('alertBannerStep1');
  const alertBannerStep2 = document.getElementById('alertBannerStep2');
  const btnSendOtp = document.getElementById('btnSendOtp');
  const btnResetPassword = document.getElementById('btnResetPassword');
  const btnBackToStep1 = document.getElementById('btnBackToStep1');

  function activateRecoveryStep(message) {
    if (step1Container) step1Container.style.display = 'none';
    if (step2Container) step2Container.style.display = 'block';
    if (message) {
      showAlert(alertBannerStep2, message, 'info');
    }
  }

  Auth.onAuthStateChange((event) => {
    if (event === 'PASSWORD_RECOVERY') {
      activateRecoveryStep('Recovery session verified! Enter your new password below.');
    }
  });

  // Initialize Supabase client so URL recovery tokens / PKCE code are automatically detected
  try {
    const hashOrQuery = window.location.hash + window.location.search;
    const isRecoveryRedirect = hashOrQuery.includes('type=recovery') || hashOrQuery.includes('code=');
    const client = await Auth.getClient();
    const { data } = await client.auth.getSession();
    if (isRecoveryRedirect && data?.session) {
      activateRecoveryStep('Recovery link verified! Enter your new password below.');
    }
  } catch (err) {
    console.warn('Supabase password recovery initialization note:', err);
  }

  if (forgotPasswordForm) {
    forgotPasswordForm.addEventListener('submit', async (e) => {
      e.preventDefault();
      hideAlert(alertBannerStep1);

      const email = document.getElementById('recoveryIdentifier').value.trim();
      if (!email || !email.includes('@')) {
        showAlert(alertBannerStep1, 'Please enter your registered email address.', 'danger');
        return;
      }

      Utils.setLoadingButton(btnSendOtp, true);

      try {
        await Auth.sendPasswordResetEmail(email);
        showAlert(
          alertBannerStep1,
          'If an account exists for this email address, a password reset link has been sent. Check your inbox and spam folder.',
          'success'
        );
      } catch (error) {
        console.error('Supabase password reset request error:', error);
        showAlert(alertBannerStep1, error.message || 'Unable to send password recovery email.', 'danger');
      } finally {
        Utils.setLoadingButton(btnSendOtp, false);
      }
    });
  }

  if (btnBackToStep1) {
    btnBackToStep1.addEventListener('click', () => {
      if (step2Container) step2Container.style.display = 'none';
      if (step1Container) step1Container.style.display = 'block';
      hideAlert(alertBannerStep2);
      hideAlert(alertBannerStep1);
    });
  }

  if (resetPasswordForm) {
    resetPasswordForm.addEventListener('submit', async (e) => {
      e.preventDefault();
      hideAlert(alertBannerStep2);

      const newPassword = document.getElementById('newPassword').value;
      const confirmPassword = document.getElementById('confirmPassword').value;

      if (!newPassword || !confirmPassword) {
        showAlert(alertBannerStep2, 'Please fill in all required fields.', 'danger');
        return;
      }

      if (newPassword.length < 6) {
        showAlert(alertBannerStep2, 'New password must be at least 6 characters long.', 'danger');
        return;
      }

      if (newPassword !== confirmPassword) {
        showAlert(alertBannerStep2, 'Passwords do not match. Please verify and re-enter.', 'danger');
        return;
      }

      Utils.setLoadingButton(btnResetPassword, true);

      try {
        await Auth.updatePassword(newPassword);
        await Auth.signOutSupabase();
        showAlert(alertBannerStep2, 'Password updated successfully! Redirecting to login...', 'success');
        setTimeout(() => {
          window.location.href = '/login.html?reset=true';
        }, 1200);
      } catch (error) {
        console.error('Update password error:', error);
        showAlert(alertBannerStep2, error.message || 'Unable to update password. Please request a fresh recovery link.', 'danger');
      } finally {
        Utils.setLoadingButton(btnResetPassword, false);
      }
    });
  }

  function showAlert(banner, message, type = 'danger') {
    if (!banner) return;
    banner.className = `alert-banner alert-banner-${type}`;
    banner.textContent = message;
    banner.style.display = 'block';
  }

  function hideAlert(banner) {
    if (!banner) return;
    banner.style.display = 'none';
  }
});
