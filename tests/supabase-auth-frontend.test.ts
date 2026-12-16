import * as fs from 'fs';
import * as path from 'path';

describe('Frontend Supabase Auth Integration & Security Boundaries', () => {
  const rootDir = path.resolve(__dirname, '..');
  const staticJsDir = path.join(rootDir, 'src/main/resources/static/js');
  const staticHtmlDir = path.join(rootDir, 'src/main/resources/static');

  test('official @supabase/supabase-js dependency and bundled browser build exist', () => {
    const pkg = JSON.parse(fs.readFileSync(path.join(rootDir, 'package.json'), 'utf8'));
    expect(pkg.dependencies['@supabase/supabase-js']).toBeTruthy();

    const bundlePath = path.join(staticJsDir, 'libs/supabase.js');
    expect(fs.existsSync(bundlePath)).toBe(true);
    expect(fs.statSync(bundlePath).size).toBeGreaterThan(50_000);
  });

  test('all HTML pages load /js/libs/supabase.js before /js/auth.js', () => {
    const htmlFiles = fs.readdirSync(staticHtmlDir).filter((f) => f.endsWith('.html'));
    expect(htmlFiles.length).toBeGreaterThanOrEqual(14);

    for (const file of htmlFiles) {
      const html = fs.readFileSync(path.join(staticHtmlDir, file), 'utf8');
      const supabaseIdx = html.indexOf('/js/libs/supabase.js');
      const authIdx = html.indexOf('/js/auth.js');
      expect(supabaseIdx).toBeGreaterThan(-1);
      expect(authIdx).toBeGreaterThan(supabaseIdx);
    }
  });

  test('auth.js and page controllers use Supabase Auth SDK and /api/v1/auth/sync', () => {
    const authJs = fs.readFileSync(path.join(staticJsDir, 'auth.js'), 'utf8');
    expect(authJs).toContain('supabase.createClient');
    expect(authJs).toContain('signInWithPassword');
    expect(authJs).toContain('signUp');
    expect(authJs).toContain('resetPasswordForEmail');
    expect(authJs).toContain('updateUser');
    expect(authJs).toContain('getSession');
    expect(authJs).toContain('refreshSession');
    expect(authJs).toContain('onAuthStateChange');
    expect(authJs).toContain("signOut({ scope: 'global' })");
    expect(authJs).toContain('identities.length === 0');
    expect(authJs).toContain('pageshow');
    expect(authJs).toContain('window.location.replace');
    expect(authJs).not.toContain('signInAnonymously');
    expect(authJs).not.toContain('signInAsGuest');
    expect(authJs).toContain('/api/v1/auth/sync');

    const loginHtml = fs.readFileSync(path.join(staticHtmlDir, 'login.html'), 'utf8');
    expect(loginHtml).not.toContain('btnContinueGuest');
    expect(loginHtml).not.toContain('Continue Without Login');

    const loginJs = fs.readFileSync(path.join(staticJsDir, 'login.js'), 'utf8');
    expect(loginJs).not.toContain('btnContinueGuest');
    expect(loginJs).not.toContain('signInAsGuest');

    const apiJs = fs.readFileSync(path.join(staticJsDir, 'api.js'), 'utf8');
    expect(apiJs).toContain('getAccessToken');
    expect(apiJs).toContain('refreshSession');
    expect(apiJs).toContain('window.location.replace');
    expect(apiJs).toContain('.vercel.app');

    const forgotJs = fs.readFileSync(path.join(staticJsDir, 'forgot-password.js'), 'utf8');
    expect(forgotJs).toContain('PASSWORD_RECOVERY');
    expect(forgotJs).toContain('sendPasswordResetEmail');
    expect(forgotJs).toContain('updatePassword');
  });

  test('protected pages require role-scoped verified Supabase session and contain no hardcoded passwords or admin secrets', () => {
    for (const file of ['farmer-dashboard.js', 'my-farm.js', 'reports.js', 'chatbot.js']) {
      const js = fs.readFileSync(path.join(staticJsDir, file), 'utf8');
      expect(js).toContain("requireRoleSession('ROLE_FARMER')");
    }
    const adminJs = fs.readFileSync(path.join(staticJsDir, 'admin-dashboard.js'), 'utf8');
    expect(adminJs).toContain("requireRoleSession('ROLE_ADMIN')");

    const forbiddenSecrets = [
      'KisanAdmin@2026',
      'Admin@SecurePass2026',
      'Farmer@123',
      'service_role',
      'DB_PASSWORD',
      'JWT_SECRET'
    ];

    const filesToScan = [
      ...fs.readdirSync(staticHtmlDir).filter((f) => f.endsWith('.html')).map((f) => path.join(staticHtmlDir, f)),
      ...fs.readdirSync(staticJsDir).filter((f) => f.endsWith('.js')).map((f) => path.join(staticJsDir, f))
    ];

    for (const filePath of filesToScan) {
      const content = fs.readFileSync(filePath, 'utf8');
      for (const secret of forbiddenSecrets) {
        expect(content).not.toContain(secret);
      }
    }
  });
});
