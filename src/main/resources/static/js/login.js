/**
 * Smart Krishi Sahayak - Login Page Controller (Supabase Auth)
 */
document.addEventListener('DOMContentLoaded', async () => {
  const urlParams = new URLSearchParams(window.location.search);

  if (urlParams.has('logout') || urlParams.has('logged_out')) {
    await Auth.signOutSupabase();
  } else {
    const existingSession = await Auth.ensureSession();
    if (existingSession) {
      Auth.redirectByRole();
      return;
    }
  }

  const loginForm = document.getElementById('loginForm');
  const alertBanner = document.getElementById('alertBanner');
  const submitBtn = document.getElementById('submitBtn');
  const btnText = document.getElementById('btnText');
  const tabFarmer = document.getElementById('tabFarmer');
  const tabAdmin = document.getElementById('tabAdmin');
  const authCard = document.getElementById('authCard');
  const authLogo = document.getElementById('authLogo');
  const loginTitle = document.getElementById('loginTitle');
  const loginSubtitle = document.getElementById('loginSubtitle');
  const registerFooterBlock = document.getElementById('registerFooterBlock');
  const identifierIcon = document.getElementById('identifierIcon');
  const phoneAuthNote = document.getElementById('phoneAuthNote');

  const mobileNumberOrEmail = document.getElementById('mobileNumberOrEmail');
  const passwordInput = document.getElementById('password');
  const togglePasswordBtn = document.getElementById('togglePasswordBtn');
  const togglePasswordIcon = document.getElementById('togglePasswordIcon');
  const capsLockWarning = document.getElementById('capsLockWarning');
  const rememberMe = document.getElementById('rememberMe');
  const kisanQuoteText = document.getElementById('kisanQuoteText');

  let currentRole = 'ROLE_FARMER';

  // Display whether Phone/SMS login is enabled on Supabase
  try {
    const cfg = await Auth.loadConfig();
    if (phoneAuthNote) {
      if (cfg.phoneAuthEnabled) {
        phoneAuthNote.textContent = 'Email or 10-digit mobile number login is active.';
      } else {
        phoneAuthNote.textContent = 'Note: Mobile SMS login requires configuring an external SMS provider in Supabase Dashboard; use your Email & Password to log in.';
      }
    }
    if (!cfg.supabaseUrl || !cfg.supabasePublishableKey) {
      showAlert('Authentication service is not configured yet (SUPABASE_URL / SUPABASE_PUBLISHABLE_KEY missing on server).', 'danger');
    }
  } catch (e) {
    // Config warning handled on submit if missing
  }

  const agriQuotes = [
    '"शेतकरी समृद्धी, देशाची प्रगती" — Indian Farmer Prosperity is National Growth',
    '"अन्नदाता सुखी भव" — May the provider of food always be prosperous & healthy',
    '"Jai Jawan, Jai Kisan" — Honoring the soldiers and farmers who sustain the nation',
    '"स्मार्ट शेती, अधिक नफा" — Science and AI technology for abundant harvests',
    '"Empowering every farm with data, precision, and verified agricultural science"'
  ];
  let quoteIndex = 0;
  if (kisanQuoteText) {
    setInterval(() => {
      quoteIndex = (quoteIndex + 1) % agriQuotes.length;
      kisanQuoteText.style.opacity = '0';
      setTimeout(() => {
        kisanQuoteText.textContent = agriQuotes[quoteIndex];
        kisanQuoteText.style.opacity = '1';
      }, 300);
    }, 7000);
  }

  const REMEMBER_KEY = 'sks_remembered_identifier';
  const savedIdentifier = localStorage.getItem(REMEMBER_KEY);
  if (savedIdentifier && mobileNumberOrEmail) {
    mobileNumberOrEmail.value = savedIdentifier;
    if (rememberMe) rememberMe.checked = true;
  }

  if (urlParams.has('expired')) {
    showAlert(I18n.getTranslation('err_session_expired') || 'Your session has expired. Please log in again to continue.', 'danger');
  } else if (urlParams.has('access_denied')) {
    showAlert(I18n.getTranslation('err_access_denied') || 'Access Denied: Administrator permission required.', 'danger');
  } else if (urlParams.has('verified')) {
    showAlert('Email verified successfully! You can now log in with your email and password.', 'success');
  } else if (urlParams.has('reset')) {
    showAlert('Your password has been updated! Please log in with your new password.', 'success');
  } else if (urlParams.has('registered')) {
    showAlert('Registration submitted! Please check your email if verification is required, then log in.', 'success');
  } else if (urlParams.has('logout') || urlParams.has('logged_out')) {
    showAlert('You have been logged out securely. Thank you for using Smart Krishi Sahayak!', 'success');
  }

  if (urlParams.get('role') === 'admin' || urlParams.get('portal') === 'admin') {
    setRoleMode('ROLE_ADMIN');
  }

  function setRoleMode(role) {
    currentRole = role;
    hideAlert();

    if (role === 'ROLE_ADMIN') {
      if (authCard) authCard.classList.add('mode-admin');
      tabAdmin.classList.add('active', 'admin-active');
      tabAdmin.setAttribute('aria-selected', 'true');
      tabFarmer.classList.remove('active');
      tabFarmer.setAttribute('aria-selected', 'false');

      if (authLogo) authLogo.innerHTML = '<i class="bi bi-shield-lock-fill"></i>';
      if (identifierIcon) identifierIcon.className = 'bi bi-shield-lock-fill input-icon-left';
      loginTitle.textContent = 'Administrator Portal';
      loginSubtitle.textContent = 'Authorized system administrator authentication via Supabase Auth.';
      btnText.textContent = 'Log In as Administrator';
      if (registerFooterBlock) {
        registerFooterBlock.style.display = 'block';
        registerFooterBlock.innerHTML = `<span>Administrator Access Info:</span> <a href="/admin-register.html" class="fw-bold ms-1" style="color: #1e3a8a;"><i class="bi bi-shield-plus me-1"></i>Provisioning Guide</a>`;
      }
    } else {
      if (authCard) authCard.classList.remove('mode-admin');
      tabFarmer.classList.add('active');
      tabFarmer.setAttribute('aria-selected', 'true');
      tabAdmin.classList.remove('active', 'admin-active');
      tabAdmin.setAttribute('aria-selected', 'false');

      if (authLogo) authLogo.innerHTML = '<i class="bi bi-flower1"></i>';
      if (identifierIcon) identifierIcon.className = 'bi bi-person-fill input-icon-left';
      loginTitle.textContent = 'Farmer Login';
      loginSubtitle.textContent = 'Log in to access your farmer dashboard, crop disease advisory, and AI assistant.';
      btnText.textContent = 'Log In as Farmer';
      if (registerFooterBlock) {
        registerFooterBlock.style.display = 'block';
        registerFooterBlock.innerHTML = `<span data-i18n="login_no_account">Don't have an account?</span> <a href="/register.html" data-i18n="login_register_link" class="fw-bold ms-1">Register here</a>`;
      }
    }
  }

  if (tabFarmer) tabFarmer.addEventListener('click', () => setRoleMode('ROLE_FARMER'));
  if (tabAdmin) tabAdmin.addEventListener('click', () => setRoleMode('ROLE_ADMIN'));

  if (togglePasswordBtn && passwordInput && togglePasswordIcon) {
    togglePasswordBtn.addEventListener('click', () => {
      const isPassword = passwordInput.type === 'password';
      passwordInput.type = isPassword ? 'text' : 'password';
      togglePasswordIcon.className = isPassword ? 'bi bi-eye' : 'bi bi-eye-slash';
    });
  }

  if (passwordInput && capsLockWarning) {
    const checkCapsLock = (e) => {
      capsLockWarning.style.display = (e.getModifierState && e.getModifierState('CapsLock'))
        ? 'inline-flex'
        : 'none';
    };
    passwordInput.addEventListener('keydown', checkCapsLock);
    passwordInput.addEventListener('keyup', checkCapsLock);
    passwordInput.addEventListener('blur', () => { capsLockWarning.style.display = 'none'; });
  }

  if (loginForm) {
    loginForm.addEventListener('submit', async (e) => {
      e.preventDefault();
      hideAlert();

      const identifier = mobileNumberOrEmail.value.trim();
      const password = passwordInput.value;

      if (!identifier || !password) {
        showAlert(I18n.getTranslation('err_required') || 'Please enter your email and password.', 'danger');
        return;
      }

      if (rememberMe && rememberMe.checked) {
        localStorage.setItem(REMEMBER_KEY, identifier);
      } else {
        localStorage.removeItem(REMEMBER_KEY);
      }

      Utils.setLoadingButton(submitBtn, true);

      try {
        const result = await Auth.signInWithPassword({
          identifier,
          password,
          expectedRole: currentRole
        });

        const profile = result.profile;
        const portalName = profile.role === 'ROLE_ADMIN' ? 'Admin Dashboard' : 'Farmer Dashboard';
        showAlert(`Authentication successful! Loading ${portalName}...`, 'success');

        setTimeout(() => {
          const redirect = urlParams.get('redirect');
          if (redirect && redirect.startsWith('/') && !redirect.startsWith('//') && !redirect.includes('\\') && !redirect.includes(':')) {
            window.location.replace(redirect);
          } else {
            Auth.redirectByRole(profile.role);
          }
        }, 350);
      } catch (error) {
        console.error('Supabase login error:', error);
        showAlert(error.message || 'Invalid login credentials. Please try again.', 'danger');
        triggerCardShake();
      } finally {
        Utils.setLoadingButton(submitBtn, false);
      }
    });
  }

  function triggerCardShake() {
    if (!authCard) return;
    authCard.style.animation = 'none';
    void authCard.offsetWidth;
    authCard.style.animation = 'shakeAnim 0.4s ease';
  }

  function showAlert(message, type = 'danger') {
    if (!alertBanner) return;
    alertBanner.className = `alert-banner alert-banner-${type}`;
    alertBanner.textContent = message;
    alertBanner.style.display = 'block';
  }

  function hideAlert() {
    if (!alertBanner) return;
    alertBanner.style.display = 'none';
  }
});

const shakeStyle = document.createElement('style');
shakeStyle.textContent = `
@keyframes shakeAnim {
  0%, 100% { transform: translateX(0); }
  20%, 60% { transform: translateX(-8px); }
  40%, 80% { transform: translateX(8px); }
}
`;
document.head.appendChild(shakeStyle);
