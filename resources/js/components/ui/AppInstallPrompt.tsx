import React from 'react';

type Platform = 'android' | 'ios';

const STORAGE_KEYS: Record<Platform, string> = {
  android: 'cg-android-app-prompt',
  ios: 'cg-ios-app-prompt',
};
const DOWNLOAD_URL = '/app/android/baixar';
const SNOOZE_DAYS = 14;
const ACCEPTED_DAYS = 60;

function readUntil(platform: Platform): number {
  try {
    return Number(window.localStorage.getItem(STORAGE_KEYS[platform]) || 0);
  } catch {
    return 0;
  }
}

function snooze(platform: Platform, days: number) {
  try {
    window.localStorage.setItem(STORAGE_KEYS[platform], String(Date.now() + days * 24 * 60 * 60 * 1000));
  } catch {
    // Sem armazenamento (navegação privada), o aviso volta na próxima visita.
  }
}

function isStandalone(): boolean {
  const legacy = (window.navigator as Navigator & { standalone?: boolean }).standalone;
  return legacy === true || window.matchMedia?.('(display-mode: standalone)').matches === true;
}

/** Plataforma a convidar, ou null quando o visitante já usa o app ou está em outro dispositivo. */
function platformToOffer(): Platform | null {
  if (typeof window === 'undefined' || isStandalone()) return null;
  if (window.location.pathname.startsWith('/app')) return null;
  const agent = window.navigator.userAgent || '';
  const params = new URLSearchParams(window.location.search);

  let platform: Platform | null = null;
  if (/Android/i.test(agent)) {
    // WebView (versões antigas do app) e fluxos iniciados pelo próprio app.
    if (/; wv\)/.test(agent) || document.referrer.startsWith('android-app://')) return null;
    if (params.get('origem') === 'android') return null;
    platform = 'android';
  } else if (/iPhone|iPad|iPod/i.test(agent) || (/Macintosh/.test(agent) && window.navigator.maxTouchPoints > 1)) {
    platform = 'ios';
  }

  return platform && readUntil(platform) < Date.now() ? platform : null;
}

function Check() {
  return (
    <span className="flex h-5 w-5 shrink-0 items-center justify-center rounded-full bg-indigo-50 text-indigo-600">
      <svg viewBox="0 0 24 24" className="h-3.5 w-3.5" fill="currentColor" aria-hidden="true">
        <path d="M9 16.17 4.83 12l-1.42 1.41L9 19 21 7l-1.41-1.41z" />
      </svg>
    </span>
  );
}

function ShareIcon() {
  return (
    <svg viewBox="0 0 24 24" className="inline h-5 w-5 -translate-y-0.5 text-sky-600" fill="none" stroke="currentColor"
      strokeWidth={2} strokeLinecap="round" strokeLinejoin="round" aria-label="Compartilhar">
      <path d="M12 3v12" />
      <path d="m8 7 4-4 4 4" />
      <path d="M8 11H6a1 1 0 0 0-1 1v8a1 1 0 0 0 1 1h12a1 1 0 0 0 1-1v-8a1 1 0 0 0-1-1h-2" />
    </svg>
  );
}

function AddIcon() {
  return (
    <svg viewBox="0 0 24 24" className="inline h-5 w-5 -translate-y-0.5 text-slate-700" fill="none" stroke="currentColor"
      strokeWidth={2} strokeLinecap="round" strokeLinejoin="round" aria-hidden="true">
      <rect x="4" y="4" width="16" height="16" rx="4" />
      <path d="M12 8v8M8 12h8" />
    </svg>
  );
}

export default function AppInstallPrompt() {
  const [platform, setPlatform] = React.useState<Platform | null>(null);
  const [visible, setVisible] = React.useState(false);
  const dialogRef = React.useRef<HTMLDivElement>(null);

  React.useEffect(() => {
    const offer = platformToOffer();
    if (!offer) return;
    const timer = window.setTimeout(() => {
      setPlatform(offer);
      window.requestAnimationFrame(() => setVisible(true));
    }, 1200);
    return () => window.clearTimeout(timer);
  }, []);

  const close = React.useCallback(
    (days: number) => {
      if (platform) snooze(platform, days);
      setVisible(false);
      window.setTimeout(() => setPlatform(null), 250);
    },
    [platform],
  );

  React.useEffect(() => {
    if (!platform) return;
    dialogRef.current?.focus({ preventScroll: true });
    const onKey = (event: KeyboardEvent) => {
      if (event.key === 'Escape') close(SNOOZE_DAYS);
    };
    const overflow = document.body.style.overflow;
    document.body.style.overflow = 'hidden';
    window.addEventListener('keydown', onKey);
    return () => {
      window.removeEventListener('keydown', onKey);
      document.body.style.overflow = overflow;
    };
  }, [platform, close]);

  if (!platform) return null;
  const ios = platform === 'ios';

  return (
    <div
      className={`fixed inset-0 z-[100] flex items-end justify-center p-0 transition-colors duration-200 sm:items-center sm:p-4 ${
        visible ? 'bg-slate-950/60 backdrop-blur-sm' : 'bg-transparent'
      }`}
      onClick={() => close(SNOOZE_DAYS)}
    >
      <div
        ref={dialogRef}
        tabIndex={-1}
        role="dialog"
        aria-modal="true"
        aria-labelledby="app-install-title"
        aria-describedby="app-install-text"
        onClick={(event) => event.stopPropagation()}
        className={`w-full max-w-md overflow-hidden rounded-t-3xl bg-white pb-[env(safe-area-inset-bottom)] shadow-2xl outline-none transition-all duration-300 ease-out sm:rounded-3xl ${
          visible ? 'translate-y-0 opacity-100' : 'translate-y-8 opacity-0'
        }`}
      >
        <div className="relative bg-gradient-to-br from-slate-900 via-indigo-900 to-violet-700 px-6 pb-6 pt-5 text-white">
          <div className="mx-auto mb-4 h-1.5 w-10 rounded-full bg-white/30 sm:hidden" aria-hidden="true" />
          <button
            type="button"
            onClick={() => close(SNOOZE_DAYS)}
            className="absolute right-4 top-4 flex h-9 w-9 items-center justify-center rounded-full bg-white/10 text-white/90 transition hover:bg-white/20 focus-visible:outline focus-visible:outline-2 focus-visible:outline-white"
            aria-label="Fechar"
          >
            <svg viewBox="0 0 24 24" className="h-5 w-5" fill="currentColor" aria-hidden="true">
              <path d="M19 6.41 17.59 5 12 10.59 6.41 5 5 6.41 10.59 12 5 17.59 6.41 19 12 13.41 17.59 19 19 17.59 13.41 12z" />
            </svg>
          </button>
          <div className="flex items-center gap-4">
            <div className="flex h-16 w-16 shrink-0 items-center justify-center rounded-2xl bg-white shadow-lg ring-4 ring-white/15">
              <img src="/img/logo.png" alt="" className="h-12 w-12 object-contain" />
            </div>
            <div>
              <p className="text-xs font-semibold uppercase tracking-[0.14em] text-white/70">
                {ios ? 'Novo · iPhone e iPad' : 'Novo · Android'}
              </p>
              <h2 id="app-install-title" className="mt-1 text-2xl font-bold leading-tight">
                {ios ? 'Currículo Gamer na sua tela de início' : 'Currículo Gamer no seu celular'}
              </h2>
            </div>
          </div>
        </div>

        <div className="px-6 pb-6 pt-5">
          {ios ? (
            <>
              <p id="app-install-text" className="text-[15px] leading-relaxed text-slate-600">
                Instale o Currículo Gamer como app: ele ganha um ícone próprio e abre em tela cheia, sem a barra do navegador.
              </p>
              <ol className="mt-5 space-y-3 text-[15px] text-slate-700">
                {[
                  <>Toque em <ShareIcon /> <strong>Compartilhar</strong> na barra do Safari.</>,
                  <>Escolha <AddIcon /> <strong>Adicionar à Tela de Início</strong>.</>,
                  <>Toque em <strong>Adicionar</strong>. Pronto!</>,
                ].map((step, index) => (
                  <li key={index} className="flex items-start gap-3 rounded-2xl bg-slate-50 px-4 py-3">
                    <span className="flex h-7 w-7 shrink-0 items-center justify-center rounded-full bg-gradient-to-br from-indigo-600 to-violet-600 text-sm font-bold text-white">
                      {index + 1}
                    </span>
                    <span className="pt-0.5 leading-relaxed">{step}</span>
                  </li>
                ))}
              </ol>
              <button
                type="button"
                onClick={() => close(ACCEPTED_DAYS)}
                className="mt-6 flex w-full items-center justify-center rounded-2xl bg-gradient-to-r from-indigo-600 to-violet-600 px-5 py-3.5 text-base font-semibold text-white shadow-lg shadow-indigo-600/25 transition hover:from-indigo-500 hover:to-violet-500"
              >
                Entendi
              </button>
            </>
          ) : (
            <>
              <p id="app-install-text" className="text-[15px] leading-relaxed text-slate-600">
                Baixe o app para Android e acompanhe seu currículo, backlog e coleção com telas feitas para o celular.
              </p>
              <ul className="mt-4 space-y-2 text-sm text-slate-700">
                {['Mesma conta Google do site', 'Atualize progresso e backlog em segundos', 'Gratuito, para Android 8 ou superior'].map(
                  (item) => (
                    <li key={item} className="flex items-center gap-2.5">
                      <Check />
                      {item}
                    </li>
                  ),
                )}
              </ul>
              <a
                href={DOWNLOAD_URL}
                onClick={() => close(ACCEPTED_DAYS)}
                className="mt-6 flex w-full items-center justify-center gap-2 rounded-2xl bg-gradient-to-r from-indigo-600 to-violet-600 px-5 py-3.5 text-base font-semibold text-white shadow-lg shadow-indigo-600/25 transition hover:from-indigo-500 hover:to-violet-500 focus-visible:outline focus-visible:outline-2 focus-visible:outline-offset-2 focus-visible:outline-indigo-600"
              >
                <svg viewBox="0 0 24 24" className="h-5 w-5" fill="currentColor" aria-hidden="true">
                  <path d="M5 20h14v-2H5v2zM19 9h-4V3H9v6H5l7 7 7-7z" />
                </svg>
                Baixar o app
              </a>
            </>
          )}
          <button
            type="button"
            onClick={() => close(SNOOZE_DAYS)}
            className="mt-2 w-full rounded-2xl px-5 py-3 text-sm font-semibold text-slate-500 transition hover:bg-slate-100 hover:text-slate-700"
          >
            Agora não
          </button>
          <p className="mt-3 text-center text-xs leading-relaxed text-slate-400">
            {ios
              ? 'No iPhone, use o Safari. Depois de instalar, entre de novo com sua conta Google no app.'
              : 'Depois de baixar, abra o arquivo. Se o Android pedir, permita instalar apps desta fonte.'}
          </p>
        </div>
      </div>
    </div>
  );
}
