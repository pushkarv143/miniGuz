import { useEffect, useState, type FormEvent } from 'react';
import { useSearchParams } from 'react-router-dom';
import { listingApi, PLOT_KINDS } from '../../api/business';
import { Icon } from '../../components/Icon';
import { ListingCard, ListingCardSkeleton } from '../../components/ListingCard';
import { EmptyState, ErrorAlert, Pagination } from '../../components/ui';
import { useApiData } from '../../hooks/useApiData';
import { convertArea, humanize } from '../../lib/format';
import { AREAS, BUDGETS, gajToSqM } from './HomePage';

const SORTS = [
  { value: 'newest', label: 'Newest first' },
  { value: 'price_asc', label: 'Price: low to high' },
  { value: 'price_desc', label: 'Price: high to low' },
  { value: 'area_desc', label: 'Largest first' },
];
const FILTER_KEYS = ['q', 'plotType', 'district', 'state', 'minPrice', 'maxPrice', 'minAreaSqM', 'saleMode'] as const;
const PAGE_SIZE = 12;

/** Public results page; every filter lives in the URL so searches can be shared and bookmarked. */
export function SearchPage() {
  const [params, setParams] = useSearchParams();
  const get = (key: string) => params.get(key) ?? '';
  const q = get('q');
  const sort = get('sort') || (q ? 'relevance' : 'newest');
  const page = Number(get('page') || 0);
  const [layout, setLayout] = useState<'grid' | 'row'>('grid');
  const [text, setText] = useState(q);
  useEffect(() => setText(q), [q]);

  const { data, error, loading } = useApiData(() => listingApi.search({
    q: q || undefined, plotType: get('plotType') || undefined, district: get('district') || undefined,
    state: get('state') || undefined, minPrice: get('minPrice') || undefined, maxPrice: get('maxPrice') || undefined,
    minAreaSqM: get('minAreaSqM') || undefined, saleMode: get('saleMode') || undefined, sort, page, size: PAGE_SIZE,
  }), [params.toString()]);

  function update(changes: Record<string, string>) {
    const next = new URLSearchParams(params);
    Object.entries(changes).forEach(([k, v]) => (v ? next.set(k, v) : next.delete(k)));
    if (!('page' in changes)) next.delete('page');
    setParams(next);
  }

  function onSearch(event: FormEvent) {
    event.preventDefault();
    update({ q: text.trim(), sort: text.trim() ? 'relevance' : '' });
  }

  const activeFilters = FILTER_KEYS.filter((k) => get(k));
  const areaGaj = get('minAreaSqM') ? String(Math.round(convertArea(Number(get('minAreaSqM')), 'GAJ'))) : '';
  const title = get('plotType') ? `${humanize(get('plotType'))} plots` : 'Plots & land';
  const where = get('district') || get('state');

  return (
    <div className="container">
      <div className="results-layout">
        <aside className="filter-panel" aria-label="Filters">
          <form onSubmit={onSearch} role="search">
            <label className="field">
              <span>Search</span>
              <div className="input-group">
                <input type="search" placeholder="Village, district, colony…" value={text} onChange={(e) => setText(e.target.value)} />
                <button type="submit" className="primary icon-only" aria-label="Search"><Icon name="search" /></button>
              </div>
            </label>
          </form>

          <h3>Plot type</h3>
          <div className="chips">
            <button type="button" className={`chip ${!get('plotType') ? 'active' : ''}`} onClick={() => update({ plotType: '' })}>Any</button>
            {PLOT_KINDS.map((t) => (
              <button key={t} type="button" className={`chip ${get('plotType') === t ? 'active' : ''}`}
                onClick={() => update({ plotType: t })}>{humanize(t)}</button>
            ))}
          </div>

          <h3>Location</h3>
          <label className="field">
            <span>District</span>
            <input defaultValue={get('district')} key={`d-${get('district')}`} placeholder="e.g. Jaipur"
              onBlur={(e) => e.target.value.trim() !== get('district') && update({ district: e.target.value.trim() })}
              onKeyDown={(e) => { if (e.key === 'Enter') update({ district: (e.target as HTMLInputElement).value.trim() }); }} />
          </label>
          <label className="field">
            <span>State</span>
            <input defaultValue={get('state')} key={`s-${get('state')}`} placeholder="e.g. Rajasthan"
              onBlur={(e) => e.target.value.trim() !== get('state') && update({ state: e.target.value.trim() })}
              onKeyDown={(e) => { if (e.key === 'Enter') update({ state: (e.target as HTMLInputElement).value.trim() }); }} />
          </label>

          <h3>Budget</h3>
          <label className="field">
            <span>Maximum price</span>
            <select value={get('maxPrice')} onChange={(e) => update({ maxPrice: e.target.value })}>
              {BUDGETS.map((b) => <option key={b.value} value={b.value}>{b.label}</option>)}
            </select>
          </label>

          <h3>Size</h3>
          <label className="field">
            <span>Minimum size</span>
            <select value={AREAS.some((a) => a.value === areaGaj) ? areaGaj : ''} onChange={(e) => update({ minAreaSqM: gajToSqM(e.target.value) })}>
              {AREAS.map((a) => <option key={a.value} value={a.value}>{a.label}</option>)}
            </select>
          </label>

          <h3>Sold as</h3>
          <div className="chips">
            {[['', 'Any'], ['WHOLE', 'Whole plot'], ['SHARED', 'Shared units']].map(([v, l]) => (
              <button key={v} type="button" className={`chip ${get('saleMode') === v ? 'active' : ''}`} onClick={() => update({ saleMode: v! })}>{l}</button>
            ))}
          </div>

          {activeFilters.length > 0 && (
            <button type="button" className="ghost wide" style={{ marginTop: '1rem' }} onClick={() => setParams(new URLSearchParams())}>
              <Icon name="x" size={15} /> Clear all filters
            </button>
          )}
        </aside>

        <section aria-live="polite">
          <div className="results-toolbar">
            <div>
              <h1>{title}{where ? ` in ${where}` : ''}{q ? ` matching “${q}”` : ''}</h1>
              <span className="muted">{data ? `${data.totalElements} verified listing${data.totalElements === 1 ? '' : 's'}` : 'Searching…'}</span>
            </div>
            <div className="actions tight">
              <label className="sr-only" htmlFor="sort">Sort</label>
              <select id="sort" style={{ width: 'auto' }} value={sort} onChange={(e) => update({ sort: e.target.value })}>
                {q && <option value="relevance">Best match</option>}
                {SORTS.map((s) => <option key={s.value} value={s.value}>{s.label}</option>)}
              </select>
              <div className="segmented" role="group" aria-label="Layout">
                <button type="button" className={layout === 'grid' ? 'active' : ''} aria-pressed={layout === 'grid'} aria-label="Grid view" onClick={() => setLayout('grid')}><Icon name="grid" size={15} /></button>
                <button type="button" className={layout === 'row' ? 'active' : ''} aria-pressed={layout === 'row'} aria-label="List view" onClick={() => setLayout('row')}><Icon name="list" size={15} /></button>
              </div>
            </div>
          </div>

          <ErrorAlert error={error} />
          {loading && <div className="listing-grid">{[0, 1, 2, 3, 4, 5].map((i) => <ListingCardSkeleton key={i} />)}</div>}
          {!loading && data && data.content.length > 0 && (
            layout === 'grid'
              ? <div className="listing-grid">{data.content.map((l) => <ListingCard key={l.id} listing={l} />)}</div>
              : <div>{data.content.map((l) => <ListingCard key={l.id} listing={l} layout="row" />)}</div>
          )}
          {!loading && data?.content.length === 0 && (
            <EmptyState icon="search" title="No plots match these filters"
              action={activeFilters.length > 0 ? <button className="primary" onClick={() => setParams(new URLSearchParams())}>Clear filters</button> : undefined}>
              Try a nearby district, a higher budget or a smaller plot size.
            </EmptyState>
          )}
          {data && data.totalPages > 1 && <Pagination page={data} onPage={(p) => { update({ page: String(p) }); window.scrollTo?.(0, 0); }} />}
        </section>
      </div>
    </div>
  );
}
