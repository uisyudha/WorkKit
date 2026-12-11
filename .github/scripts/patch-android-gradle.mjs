import fs from 'node:fs';

const gradlePath = 'android/app/build.gradle';
let gradle = fs.readFileSync(gradlePath, 'utf8');

const versionCode = Number(process.env.APP_VERSION_CODE);
const versionName = process.env.APP_VERSION_NAME;

if (!Number.isInteger(versionCode) || versionCode <= 0) {
  throw new Error(`Invalid APP_VERSION_CODE: ${process.env.APP_VERSION_CODE}`);
}
if (!versionName) {
  throw new Error('Missing APP_VERSION_NAME');
}

const vcRegex = /(versionCode(?:\s*=)?\s+)\d+/;
const vnRegex = /(versionName(?:\s*=)?\s+)["'][^"']+["']/;

if (!vcRegex.test(gradle) || !vnRegex.test(gradle)) {
  throw new Error(`Could not locate versionCode/versionName in ${gradlePath}`);
}

gradle = gradle.replace(vcRegex, `$1${versionCode}`);
gradle = gradle.replace(vnRegex, `$1"${versionName}"`);

if (process.env.USE_CUSTOM_KEYSTORE === 'true') {
  const signingBlock = [
    '    signingConfigs {',
    '        ciSigning {',
    '            storeFile rootProject.file("../android_ci_release.keystore")',
    '            storePassword System.getenv("ANDROID_KEYSTORE_PASSWORD")',
    '            keyAlias System.getenv("ANDROID_KEY_ALIAS")',
    '            keyPassword System.getenv("ANDROID_KEY_PASSWORD")',
    '        }',
    '    }',
    '',
  ].join('\n');

  gradle = gradle.replace(/android\s*\{/, `android {\n${signingBlock}`);

  if (/buildTypes\s*\{[\s\S]*?debug\s*\{/.test(gradle)) {
    gradle = gradle.replace(
      /(buildTypes\s*\{[\s\S]*?debug\s*\{)/,
      '$1\n            signingConfig signingConfigs.ciSigning'
    );
  } else {
    gradle = gradle.replace(
      /buildTypes\s*\{/,
      'buildTypes {\n        debug {\n            signingConfig signingConfigs.ciSigning\n        }'
    );
  }
} else if (fs.existsSync('.github/signing/debug.keystore')) {
  const debugSigningBlock = [
    '    signingConfigs {',
    '        debug {',
    '            storeFile rootProject.file("../.github/signing/debug.keystore")',
    '            storePassword "android"',
    '            keyAlias "androiddebugkey"',
    '            keyPassword "android"',
    '        }',
    '    }',
    '',
  ].join('\n');

  gradle = gradle.replace(/android\s*\{/, `android {\n${debugSigningBlock}`);

  if (/buildTypes\s*\{[\s\S]*?debug\s*\{/.test(gradle)) {
    gradle = gradle.replace(
      /(buildTypes\s*\{[\s\S]*?debug\s*\{)/,
      '$1\n            signingConfig signingConfigs.debug'
    );
  } else {
    gradle = gradle.replace(
      /buildTypes\s*\{/,
      'buildTypes {\n        debug {\n            signingConfig signingConfigs.debug\n        }'
    );
  }
}

fs.writeFileSync(gradlePath, gradle, 'utf8');
console.log(`Updated ${gradlePath} -> versionCode=${versionCode}, versionName="${versionName}"`);

// Ensure Android 14/15/16 predictive-back does not bypass Capacitor App backButton listener
const manifestPath = 'android/app/src/main/AndroidManifest.xml';
if (fs.existsSync(manifestPath)) {
  let manifest = fs.readFileSync(manifestPath, 'utf8');
  if (/android:enableOnBackInvokedCallback\s*=/.test(manifest)) {
    manifest = manifest.replace(
      /android:enableOnBackInvokedCallback\s*=\s*["'][^"']*["']/,
      'android:enableOnBackInvokedCallback="false"'
    );
  } else {
    manifest = manifest.replace(
      /<application\b/,
      '<application\n        android:enableOnBackInvokedCallback="false"'
    );
  }
  fs.writeFileSync(manifestPath, manifest, 'utf8');
  console.log(`Updated ${manifestPath} -> android:enableOnBackInvokedCallback="false"`);
}
