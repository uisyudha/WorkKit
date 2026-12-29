import fs from 'node:fs';
import path from 'node:path';

function copyDirRecursive(srcDir, destDir) {
  if (!fs.existsSync(srcDir)) return;
  fs.mkdirSync(destDir, { recursive: true });
  for (const entry of fs.readdirSync(srcDir, { withFileTypes: true })) {
    const srcPath = path.join(srcDir, entry.name);
    const destPath = path.join(destDir, entry.name);
    if (entry.isDirectory()) {
      copyDirRecursive(srcPath, destPath);
    } else {
      fs.copyFileSync(srcPath, destPath);
    }
  }
}

// 1. Ensure minSdkVersion >= 24 (required by Chaquopy 17)
const varsPath = 'android/variables.gradle';
if (fs.existsSync(varsPath)) {
  let vars = fs.readFileSync(varsPath, 'utf8');
  vars = vars.replace(/(minSdkVersion\s*=\s*)(\d+)/, (_, prefix, num) => {
    const clamped = Math.max(24, Number(num) || 24);
    return `${prefix}${clamped}`;
  });
  fs.writeFileSync(varsPath, vars, 'utf8');
}

// 2. Add Chaquopy Gradle plugin classpath to root android/build.gradle
const rootGradlePath = 'android/build.gradle';
if (fs.existsSync(rootGradlePath)) {
  let rootGradle = fs.readFileSync(rootGradlePath, 'utf8');
  if (!rootGradle.includes('com.chaquo.python:gradle')) {
    if (/(classpath\s+['"]com\.android\.tools\.build:gradle:[^'"]+['"])/.test(rootGradle)) {
      rootGradle = rootGradle.replace(
        /(classpath\s+['"]com\.android\.tools\.build:gradle:[^'"]+['"])/,
        `$1\n        classpath 'com.chaquo.python:gradle:17.2.0'`
      );
    } else {
      throw new Error(`Could not inject Chaquopy classpath into ${rootGradlePath}`);
    }
  }
  fs.writeFileSync(rootGradlePath, rootGradle, 'utf8');
  console.log(`Updated ${rootGradlePath} -> Chaquopy 17.2.0 classpath`);
}

// 3. Patch android/app/build.gradle: versionCode, versionName, signing, NDK ABIs & Chaquopy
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

if (!gradle.includes('com.chaquo.python')) {
  gradle = gradle.replace(
    /apply plugin:\s*['"]com\.android\.application['"]/,
    `apply plugin: 'com.android.application'\napply plugin: 'com.chaquo.python'`
  );
}

if (!gradle.includes('abiFilters')) {
  gradle = gradle.replace(
    /(defaultConfig\s*\{)/,
    `$1\n        ndk {\n            abiFilters "arm64-v8a", "armeabi-v7a"\n        }`
  );
}

if (!gradle.includes('libc++_shared.so')) {
  gradle = gradle.replace(
    /android\s*\{/,
    `android {\n    packaging {\n        jniLibs {\n            pickFirsts += ['**/libc++_shared.so']\n        }\n    }\n`
  );
}

const media3Deps = [
  '    implementation "androidx.media3:media3-transformer:1.5.1"',
  '    implementation "androidx.media3:media3-effect:1.5.1"',
  '    implementation "androidx.media3:media3-common:1.5.1"',
].join('\n');
if (!gradle.includes('androidx.media3:media3-transformer')) {
  if (/dependencies\s*\{/.test(gradle)) {
    gradle = gradle.replace(/(dependencies\s*\{)/, `$1\n${media3Deps}`);
  } else {
    gradle += `\n\ndependencies {\n${media3Deps}\n}\n`;
  }
}

const ffmpegDep = '    implementation "dev.ffmpegkit-maintained:ffmpeg-kit-full-gpl:8.1.9"';
if (!gradle.includes('dev.ffmpegkit-maintained:ffmpeg-kit-full-gpl')) {
  if (/dependencies\s*\{/.test(gradle)) {
    gradle = gradle.replace(/(dependencies\s*\{)/, `$1\n${ffmpegDep}`);
  } else {
    gradle += `\n\ndependencies {\n${ffmpegDep}\n}\n`;
  }
}

const jsEngineDep = '    implementation "androidx.javascriptengine:javascriptengine:1.0.0"';
if (!gradle.includes('androidx.javascriptengine:javascriptengine')) {
  if (/dependencies\s*\{/.test(gradle)) {
    gradle = gradle.replace(/(dependencies\s*\{)/, `$1\n${jsEngineDep}`);
  } else {
    gradle += `\n\ndependencies {\n${jsEngineDep}\n}\n`;
  }
}

const webkitDep = '    implementation "androidx.webkit:webkit:1.12.1"';
if (!gradle.includes('androidx.webkit:webkit')) {
  if (/dependencies\s*\{/.test(gradle)) {
    gradle = gradle.replace(/(dependencies\s*\{)/, `$1\n${webkitDep}`);
  } else {
    gradle += `\n\ndependencies {\n${webkitDep}\n}\n`;
  }
}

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

  if (!/signingConfigs\s*\{/.test(gradle)) {
    gradle = gradle.replace(/android\s*\{/, `android {\n${signingBlock}`);
  }

  if (/buildTypes\s*\{[\s\S]*?debug\s*\{/.test(gradle)) {
    if (!/signingConfig\s+signingConfigs\.ciSigning/.test(gradle)) {
      gradle = gradle.replace(
        /(buildTypes\s*\{[\s\S]*?debug\s*\{)/,
        '$1\n            signingConfig signingConfigs.ciSigning'
      );
    }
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

  if (!/signingConfigs\s*\{/.test(gradle)) {
    gradle = gradle.replace(/android\s*\{/, `android {\n${debugSigningBlock}`);
  }

  if (/buildTypes\s*\{[\s\S]*?debug\s*\{/.test(gradle)) {
    if (!/signingConfig\s+signingConfigs\.debug/.test(gradle)) {
      gradle = gradle.replace(
        /(buildTypes\s*\{[\s\S]*?debug\s*\{)/,
        '$1\n            signingConfig signingConfigs.debug'
      );
    }
  } else {
    gradle = gradle.replace(
      /buildTypes\s*\{/,
      'buildTypes {\n        debug {\n            signingConfig signingConfigs.debug\n        }'
    );
  }
}

if (!gradle.includes('chaquopy {')) {
  gradle += `

chaquopy {
    defaultConfig {
        version "3.11"
        buildPython System.getenv("CHAQUOPY_BUILD_PYTHON") ?: "python3"
        pip {
            install "certifi"
            install "requests"
            install "urllib3"
            install "websockets"
            install "pycryptodomex"
            install "yt-dlp"
            install "yt-dlp-ejs"
        }
    }
}
`;
}

fs.writeFileSync(gradlePath, gradle, 'utf8');
console.log(`Updated ${gradlePath} -> versionCode=${versionCode}, versionName="${versionName}", Chaquopy yt-dlp configured`);

// 4. Ensure Android 14/15/16 predictive-back + Foreground Service permissions & service declaration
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

  const requiredPermissions = [
    'android.permission.POST_NOTIFICATIONS',
    'android.permission.READ_MEDIA_IMAGES',
    'android.permission.FOREGROUND_SERVICE',
    'android.permission.FOREGROUND_SERVICE_DATA_SYNC',
    'android.permission.FOREGROUND_SERVICE_MEDIA_PLAYBACK',
    'android.permission.WAKE_LOCK',
  ];
  for (const perm of requiredPermissions) {
    if (!manifest.includes(perm)) {
      manifest = manifest.replace(
        /<application\b/,
        `<uses-permission android:name="${perm}" />\n\n    <application`
      );
    }
  }

  // Ensure MainActivity supports Android System PiP without recreating WebView on resize
  if (manifest.includes('.MainActivity') || manifest.includes('MainActivity')) {
    const pipConfig =
      'orientation|keyboardHidden|keyboard|screenSize|smallestScreenSize|locale|layoutDirection|fontScale|screenLayout|density|uiMode';
    manifest = manifest.replace(
      /(<activity[^>]*android:name=["'][^"']*MainActivity["'][^>]*)(>)/,
      (_, attrs, close) => {
        let nextAttrs = attrs;
        if (!/android:supportsPictureInPicture\s*=/.test(nextAttrs)) {
          nextAttrs += '\n            android:supportsPictureInPicture="true"';
        } else {
          nextAttrs = nextAttrs.replace(
            /android:supportsPictureInPicture\s*=\s*["'][^"']*["']/,
            'android:supportsPictureInPicture="true"'
          );
        }
        if (/android:configChanges\s*=/.test(nextAttrs)) {
          nextAttrs = nextAttrs.replace(
            /android:configChanges\s*=\s*["'][^"']*["']/,
            `android:configChanges="${pipConfig}"`
          );
        } else {
          nextAttrs += `\n            android:configChanges="${pipConfig}"`;
        }
        return `${nextAttrs}${close}`;
      }
    );
  }

  if (!manifest.includes('WorkKitForegroundService')) {
    manifest = manifest.replace(
      /<\/application>/,
      `        <service\n            android:name=".WorkKitForegroundService"\n            android:exported="false"\n            android:foregroundServiceType="dataSync|mediaPlayback" />\n    </application>`
    );
  } else {
    manifest = manifest.replace(
      /android:foregroundServiceType="dataSync"/,
      'android:foregroundServiceType="dataSync|mediaPlayback"'
    );
  }

  fs.writeFileSync(manifestPath, manifest, 'utf8');
  console.log(`Updated ${manifestPath} -> predictive back disabled, PiP, FGS mediaPlayback & notification permissions configured`);
}

// 5. Copy native Android Java plugin + Python extractor into android/app/src/main
copyDirRecursive('native-android/python', 'android/app/src/main/python');
copyDirRecursive('native-android/java', 'android/app/src/main/java');
console.log('Copied native-android Java & Python modules into android/app/src/main');
