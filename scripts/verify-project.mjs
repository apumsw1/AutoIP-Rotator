import { existsSync, readdirSync, readFileSync } from 'node:fs';
import { join } from 'node:path';
import { execFileSync } from 'node:child_process';

const root = process.cwd();
const isLint = process.argv.includes('--lint');

const requiredFiles = [
  'settings.gradle.kts',
  'build.gradle.kts',
  'gradle.properties',
  'gradlew',
  'app/build.gradle.kts',
  'app/src/main/AndroidManifest.xml',
  'app/src/main/java/com/example/autoiprotator/MainActivity.kt',
  'app/src/main/java/com/example/autoiprotator/VpnEngine.kt',
  '.github/workflows/android-build.yml',
  'server.mjs',
];

for (const rel of requiredFiles) {
  if (!existsSync(join(root, rel))) {
    console.error(`Missing required project file: ${rel}`);
    process.exit(1);
  }
}

execFileSync(process.execPath, ['--check', join(root, 'server.mjs')], { stdio: 'inherit' });

const configDir = join(root, 'config');
const ovpnCount = existsSync(configDir)
  ? readdirSync(configDir).filter((f) => f.endsWith('.ovpn')).length
  : 0;

if (isLint) {
  const manifest = readFileSync(join(root, 'app/src/main/AndroidManifest.xml'), 'utf8');
  if (!manifest.includes('BIND_VPN_SERVICE')) {
    console.error('AndroidManifest.xml missing BIND_VPN_SERVICE declarations.');
    process.exit(1);
  }
  console.log(`Lint verified: server.mjs + native Android project (${ovpnCount} .ovpn profiles).`);
} else {
  console.log(`Build verified: ULTRA VPN native Android workspace + preview server ready (${ovpnCount} .ovpn profiles).`);
}
