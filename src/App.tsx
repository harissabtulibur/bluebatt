import React, {useMemo, useState} from 'react';
import {Check, Copy, Download, FileCode2, GitBranch, Search} from 'lucide-react';
import {PhoneSimulator} from './components/PhoneSimulator';
import {
  downloadAndroidProjectZip,
  FileCategory,
  getAndroidProjectFiles,
} from './data/androidFiles';

export default function App() {
  const allFiles = useMemo(() => getAndroidProjectFiles(), []);
  const [selectedCategory, setSelectedCategory] = useState<FileCategory>('all');
  const [searchQuery, setSearchQuery] = useState('');
  const [activePath, setActivePath] = useState<string>(
    allFiles[0]?.path ?? 'app/src/main/java/com/harissabtulibur/bluebatt/MainActivity.kt',
  );
  const [copiedPath, setCopiedPath] = useState<string | null>(null);
  const [isDownloading, setIsDownloading] = useState(false);

  const filteredFiles = useMemo(() => {
    const q = searchQuery.trim().toLowerCase();
    return allFiles.filter((file) => {
      const matchesCategory = selectedCategory === 'all' || file.category === selectedCategory;
      const matchesQuery =
        q.length === 0 ||
        file.name.toLowerCase().includes(q) ||
        file.path.toLowerCase().includes(q);
      return matchesCategory && matchesQuery;
    });
  }, [allFiles, selectedCategory, searchQuery]);

  const activeFile = useMemo(
    () => allFiles.find((f) => f.path === activePath) ?? filteredFiles[0] ?? allFiles[0],
    [allFiles, filteredFiles, activePath],
  );

  const handleCopy = async () => {
    if (!activeFile) return;
    await navigator.clipboard.writeText(activeFile.content);
    setCopiedPath(activeFile.path);
    window.setTimeout(() => setCopiedPath(null), 1600);
  };

  const handleDownloadZip = async () => {
    setIsDownloading(true);
    try {
      await downloadAndroidProjectZip(allFiles);
    } finally {
      setIsDownloading(false);
    }
  };

  return (
    <div className="min-h-screen bg-slate-50 text-slate-900">
      {/* 3-Zone Top Bar */}
      <header className="sticky top-0 z-30 bg-white/95 backdrop-blur border-b border-slate-200">
        <div className="max-w-7xl mx-auto px-6 h-16 flex items-center justify-between gap-8">
          <a
            href="#top"
            className="text-lg font-bold tracking-tight text-slate-900 whitespace-nowrap shrink-0"
          >
            BlueBatt
          </a>

          <nav className="hidden md:flex items-center gap-6 text-sm font-medium text-slate-600">
            <a
              href="#simulator"
              className="hover:text-slate-900 transition-colors whitespace-nowrap shrink-0"
            >
              Simulator
            </a>
            <a
              href="#source-explorer"
              className="hover:text-slate-900 transition-colors whitespace-nowrap shrink-0"
            >
              Kode Sumber
            </a>
            <a
              href="#github-actions"
              className="hover:text-slate-900 transition-colors whitespace-nowrap shrink-0"
            >
              GitHub Actions
            </a>
          </nav>

          <button
            type="button"
            onClick={handleDownloadZip}
            disabled={isDownloading}
            className="inline-flex items-center gap-2 px-4 py-2 text-xs font-semibold text-white bg-blue-600 hover:bg-blue-700 active:scale-[0.98] rounded-lg transition-all whitespace-nowrap shrink-0 disabled:opacity-60"
          >
            <Download className="w-3.5 h-3.5" />
            {isDownloading ? 'Menyiapkan...' : 'Download ZIP'}
          </button>
        </div>
      </header>

      {/* Main Content */}
      <main id="top" className="max-w-7xl mx-auto px-6 py-8 space-y-10">
        {/* Intro Summary */}
        <section className="flex flex-col lg:flex-row lg:items-end justify-between gap-6 border-b border-slate-200 pb-6">
          <div className="space-y-2 max-w-2xl">
            <h1 className="text-3xl font-bold tracking-tight text-slate-900 text-balance">
              Project Android Kotlin BlueBatt Lengkap &amp; Siap Build APK
            </h1>
            <div className="flex flex-wrap items-center gap-2 text-xs text-slate-500">
              <span>Package: com.harissabtulibur.bluebatt</span>
              <span aria-hidden="true">·</span>
              <span>Author: harissabtulibur</span>
              <span aria-hidden="true">·</span>
              <span className="tabular-nums">{allFiles.length} File Siap Push ke GitHub</span>
            </div>
          </div>

          <div className="flex items-center gap-3 shrink-0">
            <button
              type="button"
              onClick={() => {
                setSelectedCategory('gradle');
                const workflow = allFiles.find((f) => f.path === '.github/workflows/build.yml');
                if (workflow) setActivePath(workflow.path);
              }}
              className="inline-flex items-center gap-2 px-4 py-2 text-xs font-medium text-slate-700 bg-white border border-slate-200 hover:border-slate-300 rounded-lg transition-colors whitespace-nowrap"
            >
              <GitBranch className="w-3.5 h-3.5 text-blue-600" />
              Lihat build.yml
            </button>
          </div>
        </section>

        {/* 2-Column Workspace: Interactive Simulator + Code Explorer */}
        <section
          id="simulator"
          className="grid grid-cols-1 lg:grid-cols-12 gap-8 items-start"
        >
          {/* Left: Interactive Android App Simulator */}
          <div className="lg:col-span-5 flex justify-center">
            <PhoneSimulator />
          </div>

          {/* Right: Complete Source Code Browser */}
          <div
            id="source-explorer"
            className="lg:col-span-7 bg-white border border-slate-200 rounded-2xl overflow-hidden flex flex-col"
          >
            {/* Toolbar */}
            <div className="p-4 border-b border-slate-200 flex flex-col sm:flex-row sm:items-center justify-between gap-3">
              <div className="flex items-center gap-1 p-1 bg-slate-100 rounded-lg overflow-x-auto">
                {(
                  [
                    ['all', 'Semua'],
                    ['kotlin', 'Kotlin'],
                    ['xml', 'XML'],
                    ['gradle', 'Gradle & CI'],
                  ] as const
                ).map(([cat, label]) => (
                  <button
                    key={cat}
                    type="button"
                    onClick={() => setSelectedCategory(cat)}
                    className={`px-3 py-1.5 text-xs font-medium rounded-md transition-colors whitespace-nowrap shrink-0 ${
                      selectedCategory === cat
                        ? 'bg-white text-slate-900 shadow-sm'
                        : 'text-slate-600 hover:text-slate-900'
                    }`}
                  >
                    {label}
                  </button>
                ))}
              </div>

              <div className="relative">
                <Search className="w-3.5 h-3.5 text-slate-400 absolute left-3 top-1/2 -translate-y-1/2" />
                <input
                  type="text"
                  value={searchQuery}
                  onChange={(e) => setSearchQuery(e.target.value)}
                  placeholder="Cari file..."
                  className="pl-8 pr-3 py-1.5 text-xs bg-slate-50 border border-slate-200 rounded-lg focus:outline-none focus:border-blue-600 w-full sm:w-48"
                />
              </div>
            </div>

            {/* File Selector + Code Viewer Split */}
            <div className="grid grid-cols-1 md:grid-cols-12 min-h-[600px] max-h-[680px]">
              {/* File List */}
              <div className="md:col-span-4 border-b md:border-b-0 md:border-r border-slate-200 overflow-y-auto max-h-[240px] md:max-h-[680px] bg-slate-50/60 p-2 space-y-0.5">
                {filteredFiles.length === 0 ? (
                  <div className="p-4 text-xs text-slate-500 text-center">
                    Tidak ada file yang cocok.
                  </div>
                ) : (
                  filteredFiles.map((file) => {
                    const isActive = activeFile?.path === file.path;
                    return (
                      <button
                        key={file.path}
                        type="button"
                        onClick={() => setActivePath(file.path)}
                        className={`w-full text-left px-2.5 py-2 rounded-lg text-xs transition-colors flex items-start gap-2 ${
                          isActive
                            ? 'bg-blue-600 text-white font-medium'
                            : 'text-slate-700 hover:bg-slate-200/70'
                        }`}
                      >
                        <FileCode2
                          className={`w-3.5 h-3.5 mt-0.5 shrink-0 ${
                            isActive ? 'text-blue-100' : 'text-slate-400'
                          }`}
                        />
                        <div className="min-w-0">
                          <div className="truncate">{file.name}</div>
                          <div
                            className={`text-[10px] truncate ${
                              isActive ? 'text-blue-100' : 'text-slate-400'
                            }`}
                          >
                            {file.path}
                          </div>
                        </div>
                      </button>
                    );
                  })
                )}
              </div>

              {/* Code Content */}
              <div className="md:col-span-8 flex flex-col min-w-0 bg-slate-950 text-slate-100">
                <div className="px-4 py-2.5 bg-slate-900 border-b border-slate-800 flex items-center justify-between gap-3">
                  <span className="text-xs font-mono text-slate-300 truncate">
                    {activeFile?.path}
                  </span>
                  <button
                    type="button"
                    onClick={handleCopy}
                    className="inline-flex items-center gap-1.5 px-2.5 py-1 text-xs font-medium bg-slate-800 hover:bg-slate-700 text-slate-200 rounded-md transition-colors whitespace-nowrap shrink-0"
                  >
                    {copiedPath === activeFile?.path ? (
                      <>
                        <Check className="w-3.5 h-3.5 text-emerald-400" />
                        Tersalin
                      </>
                    ) : (
                      <>
                        <Copy className="w-3.5 h-3.5" />
                        Salin
                      </>
                    )}
                  </button>
                </div>

                <div className="flex-1 overflow-auto p-4">
                  <pre className="text-xs leading-relaxed font-mono text-slate-100 whitespace-pre">
                    <code>{activeFile?.content}</code>
                  </pre>
                </div>
              </div>
            </div>
          </div>
        </section>

        {/* GitHub Actions Auto-Build & Release Summary */}
        <section
          id="github-actions"
          className="bg-white border border-slate-200 rounded-2xl p-6 space-y-4"
        >
          <div className="flex flex-col sm:flex-row sm:items-center justify-between gap-4">
            <div>
              <h2 className="text-lg font-bold text-slate-900">
                Sistem Versioning &amp; Build APK Otomatis di GitHub Actions
              </h2>
              <p className="text-sm text-slate-600 mt-1">
                Ekstrak file ZIP di atas lalu push ke branch <code className="font-mono text-xs bg-slate-100 px-1.5 py-0.5 rounded">main</code>. Workflow <code className="font-mono text-xs bg-slate-100 px-1.5 py-0.5 rounded">.github/workflows/build.yml</code> otomatis mengompilasi APK dan merilisnya.
              </p>
            </div>
          </div>

          <div className="grid grid-cols-1 md:grid-cols-4 gap-4 pt-2">
            <div className="p-4 rounded-xl bg-slate-50 border border-slate-200">
              <div className="text-xs font-semibold text-slate-900">1. Push ke main</div>
              <p className="text-xs text-slate-600 mt-1">
                Trigger otomatis setiap commit baru masuk ke branch <span className="font-mono">main</span> menggunakan JDK 17.
              </p>
            </div>
            <div className="p-4 rounded-xl bg-slate-50 border border-slate-200">
              <div className="text-xs font-semibold text-slate-900">2. Versi Naik Otomatis</div>
              <p className="text-xs text-slate-600 mt-1">
                <span className="font-mono">versionCode = run_number</span> dan <span className="font-mono">versionName = 1.0.&#123;run_number&#125;</span>.
              </p>
            </div>
            <div className="p-4 rounded-xl bg-slate-50 border border-slate-200">
              <div className="text-xs font-semibold text-slate-900">3. Build &amp; Rename APK</div>
              <p className="text-xs text-slate-600 mt-1">
                Menjalankan <span className="font-mono">./gradlew assembleDebug</span> lalu rename ke <span className="font-mono">BlueBatt-v1.0.&#123;n&#125;.apk</span>.
              </p>
            </div>
            <div className="p-4 rounded-xl bg-slate-50 border border-slate-200">
              <div className="text-xs font-semibold text-slate-900">4. Auto Release GitHub</div>
              <p className="text-xs text-slate-600 mt-1">
                Upload artifact dan membuat GitHub Release bertag <span className="font-mono">v1.0.&#123;n&#125;</span> beserta file APK.
              </p>
            </div>
          </div>
        </section>
      </main>

      <footer className="border-t border-slate-200 bg-white mt-12">
        <div className="max-w-7xl mx-auto px-6 py-5 flex flex-col sm:flex-row items-center justify-between gap-2 text-xs text-slate-500">
          <span>© 2026 harissabtulibur - BlueBatt</span>
          <span>com.harissabtulibur.bluebatt</span>
        </div>
      </footer>
    </div>
  );
}
