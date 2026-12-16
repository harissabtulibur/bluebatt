import JSZip from 'jszip';
import buildWorkflowRaw from '../../bluebatt-android/.github/workflows/build.yml?raw';
import gradlewRaw from '../../bluebatt-android/gradlew?raw';
import gradlewBatRaw from '../../bluebatt-android/gradlew.bat?raw';
import gradlePropertiesRaw from '../../bluebatt-android/gradle.properties?raw';
import gradleWrapperPropsRaw from '../../bluebatt-android/gradle/wrapper/gradle-wrapper.properties?raw';

export type FileCategory = 'all' | 'kotlin' | 'xml' | 'gradle';

export interface AndroidProjectFile {
  path: string;
  name: string;
  category: Exclude<FileCategory, 'all'>;
  language: string;
  content: string;
}

const globModules = import.meta.glob('/bluebatt-android/**/*', {
  query: '?raw',
  import: 'default',
  eager: true,
}) as Record<string, string>;

function classifyCategory(path: string): Exclude<FileCategory, 'all'> {
  if (path.endsWith('.kt')) return 'kotlin';
  if (path.endsWith('.xml')) return 'xml';
  return 'gradle';
}

function detectLanguage(path: string): string {
  if (path.endsWith('.kt')) return 'kotlin';
  if (path.endsWith('.xml')) return 'xml';
  if (path.endsWith('.yml') || path.endsWith('.yaml')) return 'yaml';
  if (path.endsWith('.gradle')) return 'groovy';
  if (path.endsWith('.md')) return 'markdown';
  return 'text';
}

const PRIORITY_ORDER: string[] = [
  'app/src/main/java/com/harissabtulibur/bluebatt/MainActivity.kt',
  'app/src/main/java/com/harissabtulibur/bluebatt/AboutActivity.kt',
  'app/src/main/java/com/harissabtulibur/bluebatt/PermissionHelper.kt',
  'app/src/main/java/com/harissabtulibur/bluebatt/BluetoothBatteryHelper.kt',
  'app/src/main/java/com/harissabtulibur/bluebatt/FloatingBatteryService.kt',
  'app/src/main/java/com/harissabtulibur/bluebatt/FloatingKeyboardService.kt',
  'app/src/main/java/com/harissabtulibur/bluebatt/KeyCaptureAccessibilityService.kt',
  'app/src/main/java/com/harissabtulibur/bluebatt/KeyMapper.kt',
  'app/src/main/java/com/harissabtulibur/bluebatt/FloatingSettings.kt',
  'app/src/main/java/com/harissabtulibur/bluebatt/FloatingSettingsBottomSheet.kt',
  'app/src/main/java/com/harissabtulibur/bluebatt/DeviceAdapter.kt',
  'app/src/main/res/layout/activity_main.xml',
  'app/src/main/res/layout/activity_about.xml',
  'app/src/main/res/layout/item_device.xml',
  'app/src/main/res/layout/floating_battery.xml',
  'app/src/main/res/layout/floating_keyboard.xml',
  'app/src/main/res/layout/bottom_sheet_floating_settings.xml',
  'app/src/main/AndroidManifest.xml',
  'app/src/main/res/xml/accessibility_service_config.xml',
  'app/build.gradle',
  'build.gradle',
  'settings.gradle',
  '.github/workflows/build.yml',
];

export function getAndroidProjectFiles(): AndroidProjectFile[] {
  const fileMap = new Map<string, string>();

  for (const [rawPath, content] of Object.entries(globModules)) {
    const normalized = rawPath.replace(/^\/bluebatt-android\//, '');
    fileMap.set(normalized, content);
  }

  // Ensure dotfiles and wrapper scripts are always present
  fileMap.set('.github/workflows/build.yml', buildWorkflowRaw);
  fileMap.set('gradlew', gradlewRaw);
  fileMap.set('gradlew.bat', gradlewBatRaw);
  fileMap.set('gradle.properties', gradlePropertiesRaw);
  fileMap.set('gradle/wrapper/gradle-wrapper.properties', gradleWrapperPropsRaw);

  const files: AndroidProjectFile[] = Array.from(fileMap.entries()).map(([path, content]) => ({
    path,
    name: path.split('/').pop() || path,
    category: classifyCategory(path),
    language: detectLanguage(path),
    content,
  }));

  files.sort((a, b) => {
    const idxA = PRIORITY_ORDER.indexOf(a.path);
    const idxB = PRIORITY_ORDER.indexOf(b.path);
    if (idxA !== -1 && idxB !== -1) return idxA - idxB;
    if (idxA !== -1) return -1;
    if (idxB !== -1) return 1;
    return a.path.localeCompare(b.path);
  });

  return files;
}

export async function downloadAndroidProjectZip(files: AndroidProjectFile[]): Promise<void> {
  const zip = new JSZip();

  for (const file of files) {
    if (file.path === 'gradlew') {
      zip.file(file.path, file.content, {unixPermissions: '755'});
    } else {
      zip.file(file.path, file.content);
    }
  }

  const blob = await zip.generateAsync({type: 'blob'});
  const url = URL.createObjectURL(blob);
  const anchor = document.createElement('a');
  anchor.href = url;
  anchor.download = 'BlueBatt-Android.zip';
  document.body.appendChild(anchor);
  anchor.click();
  document.body.removeChild(anchor);
  URL.revokeObjectURL(url);
}
