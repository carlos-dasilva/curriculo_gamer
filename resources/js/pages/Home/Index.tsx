import React from 'react';
import { router, usePage } from '@inertiajs/react';
import AppLayout from '@/components/layouts/AppLayout';
import Hero from '@/components/ui/Hero';
import GameCards, { type GameCard } from '@/components/ui/GameCards';
import Pagination from '@/components/ui/Pagination';
import Button from '@/components/ui/Button';
import Input from '@/components/ui/Input';
import strings from '@/i18n/pt-BR/home.json';

type Paginator<T> = {
  data: T[];
  current_page: number;
  last_page: number;
  per_page: number;
  total: number;
  links: { url: string | null; label: string; active: boolean }[];
};

type Props = {
  games?: Paginator<GameCard>;
  mobile?: boolean;
  flash?: { success?: string; error?: string };
  filters?: { q?: string; sub?: boolean; dub?: boolean };
};

type CatalogResponse = { url: string; games: Paginator<GameCard> | null };

export default function HomeIndex({ games, mobile = false, flash, filters }: Props) {
  const { url } = usePage();
  const [q, setQ] = React.useState<string>(filters?.q || '');
  const [sub, setSub] = React.useState<boolean>(!!filters?.sub);
  const [dub, setDub] = React.useState<boolean>(!!filters?.dub);
  const [catalog, setCatalog] = React.useState<CatalogResponse>();
  const [attempt, setAttempt] = React.useState(0);

  const params = new URLSearchParams();
  if (filters?.q) params.set('q', filters.q);
  if (filters?.sub) params.set('sub', '1');
  if (filters?.dub) params.set('dub', '1');
  const pageNumber = new URLSearchParams(url.split('?')[1]).get('page');
  if (pageNumber) params.set('page', pageNumber);
  const catalogUrl = '/api/mobile/v1/catalogo?' + params.toString();

  React.useEffect(() => {
    if (!mobile) return;

    setQ(filters?.q || '');
    setSub(!!filters?.sub);
    setDub(!!filters?.dub);
  }, [mobile, filters?.q, filters?.sub, filters?.dub]);

  React.useEffect(() => {
    if (!mobile) return;

    const controller = new AbortController();
    const load = async () => {
      try {
        const response = await fetch(catalogUrl, {
          signal: controller.signal,
          credentials: 'omit',
          headers: { Accept: 'application/json' },
        });
        if (!response.ok) throw new Error('Catálogo indisponível');
        const games: Paginator<GameCard> = await response.json();
        if (!controller.signal.aborted) setCatalog({ url: catalogUrl, games });
      } catch {
        if (!controller.signal.aborted) setCatalog({ url: catalogUrl, games: null });
      }
    };

    void load();
    return () => controller.abort();
  }, [mobile, catalogUrl, attempt]);

  const result = mobile ? (catalog?.url === catalogUrl ? catalog.games : undefined) : games;
  const links = result?.links.map((link) => {
    if (!mobile || !link.url) return link;
    return { ...link, url: '/app' + new URL(link.url, window.location.origin).search };
  });

  const handleCta = () => {
    const el = document.getElementById('sites');
    if (el) el.scrollIntoView({ behavior: 'smooth', block: 'start' });
  };

  const apply = (e: React.FormEvent) => {
    e.preventDefault();
    const params: Record<string, string | number> = {};
    if (q.trim()) params.q = q.trim();
    if (sub) params.sub = 1;
    if (dub) params.dub = 1;
    router.get(mobile ? '/app' : '/', params, { preserveScroll: true, preserveState: true });
  };

  return (
    <AppLayout
      title="Currículo Gamer"
      description="Explore jogos legendados e dublados em PT-BR e organize seu currículo gamer."
      canonical={mobile ? 'https://curriculogamer.com.br/' : undefined}
      noIndex={mobile}
    >
      <main>
        {/* SEO: garantir um h1 único e descritivo */}
        <h1 className="sr-only">Currículo Gamer — Descubra, filtre e organize seus jogos</h1>

        {flash?.error && (
          <div className="mx-auto max-w-7xl px-4 pt-4 sm:px-6 lg:px-8">
            <div className="rounded-md border border-red-200 bg-red-50 p-3 text-sm text-red-800" role="alert">
              {flash.error}
            </div>
          </div>
        )}

        <Hero onCtaClick={handleCta} />

        {/* Filtros (server-side) */}
        <section aria-label="Filtros de busca" className="mx-auto max-w-5xl px-4 sm:px-6 lg:px-8">
          <form onSubmit={apply} className="mb-4 rounded-lg border border-gray-200 bg-white p-3 shadow-sm">
            <div className="flex flex-col gap-3 sm:flex-row sm:items-end">
              <div className="sm:flex-1">
                <Input
                  id="q"
                  label="Buscar"
                  value={q}
                  maxLength={mobile ? 200 : undefined}
                  onChange={(e) => setQ(e.target.value)}
                  placeholder={strings.cards.buscaPlaceholder}
                />
              </div>
              <div className="flex flex-wrap items-center gap-2">
                <Button
                  type="button"
                  aria-pressed={!!sub}
                  onClick={() => setSub((v) => !v)}
                  variant={sub ? 'primary' : 'outline'}
                  size="sm"
                  pill
                  className="gap-2"
                >
                  <span className="sm:hidden">Legendado</span>
                  <span className="hidden sm:inline">Legendado em PT-BR</span>
                </Button>
                <Button
                  type="button"
                  aria-pressed={!!dub}
                  onClick={() => setDub((v) => !v)}
                  variant={dub ? 'primary' : 'outline'}
                  size="sm"
                  pill
                  className="gap-2"
                >
                  <span className="sm:hidden">Dublado</span>
                  <span className="hidden sm:inline">Dublado em PT-BR</span>
                </Button>
              </div>
              <div>
                <Button type="submit" variant="primary">Aplicar filtros</Button>
              </div>
            </div>
          </form>
        </section>

        {/* Reduz a largura para igualar o tamanho dos cards do /curriculo */}
        <div className="mx-auto max-w-5xl">
          {result ? (
            <>
              <GameCards games={result.data} disableLocalFilters />
              {links && <Pagination links={links} />}
            </>
          ) : result === null ? (
            <div id="sites" className="space-y-3 px-4 py-12 text-center">
              <p role="alert">Não foi possível carregar o catálogo.</p>
              <Button type="button" onClick={() => {
                setCatalog(undefined);
                setAttempt((value) => value + 1);
              }}>
                Tentar novamente
              </Button>
            </div>
          ) : (
            <p id="sites" role="status" className="px-4 py-12 text-center text-gray-600">
              Carregando jogos…
            </p>
          )}
        </div>
      </main>
    </AppLayout>
  );
}


