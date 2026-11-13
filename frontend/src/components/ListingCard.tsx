import { Link } from 'react-router-dom';
import { listingApi, type Listing } from '../api/business';
import { area, humanize, perGaj, place, priceRange } from '../lib/format';
import { Icon } from './Icon';
import { PlotArt } from './PlotArt';

export function ListingMedia({ listing: l }: { listing: Listing }) {
  return (
    <div className="listing-media">
      {l.coverMediaId
        ? <img src={listingApi.mediaUrl(l.id, l.coverMediaId)} alt={l.title} loading="lazy" />
        : <PlotArt seed={l.id} kind={l.plotType} label={l.title} />}
      <div className="overlay-tags">
        <span className="ok">✓ Verified</span>
        {l.saleMode === 'SHARED' && <span>{l.unitsTotal} units</span>}
        {l.status === 'SOLD_OUT' && <span>Sold out</span>}
        {l.distanceKm != null && <span>{l.distanceKm} km away</span>}
      </div>
    </div>
  );
}

/** One listing in a grid (home, search, saved) or as a wide row (search list view). */
export function ListingCard({ listing: l, layout = 'grid' }: { listing: Listing; layout?: 'grid' | 'row' }) {
  const available = l.units.filter((u) => u.status === 'AVAILABLE');
  const cheapest = available.length ? available.reduce((a, b) => (a.price <= b.price ? a : b)) : null;
  const body = (
    <div className="listing-body">
      <div className="listing-price">
        {priceRange(l.priceFrom, l.priceTo)}
        {cheapest && <small>{perGaj(cheapest.price, cheapest.areaSqM)}</small>}
      </div>
      <div className="listing-title" title={l.title}>{l.title}</div>
      <div className="listing-loc"><Icon name="pin" size={14} /> {place(l.village, l.district, l.state)}</div>
      {layout === 'row' && l.description && (
        <p className="muted small" style={{ margin: '0.4rem 0 0', display: '-webkit-box', WebkitLineClamp: 2, WebkitBoxOrient: 'vertical', overflow: 'hidden' }}>
          {l.description}
        </p>
      )}
      <div className="listing-meta">
        <span><Icon name="ruler" size={14} /> {area(l.areaSqM)}</span>
        <span><Icon name="plot" size={14} /> {humanize(l.plotType)}</span>
        <span><Icon name="grid" size={14} /> {l.unitsAvailable}/{l.unitsTotal} available</span>
      </div>
      {layout === 'row' && (
        <div className="row-foot">
          <span className="muted small">{l.listingCode} · token {l.tokenPercent}% to reserve</span>
          <span className="button primary sm">View details <Icon name="arrowRight" size={14} /></span>
        </div>
      )}
    </div>
  );
  return (
    <Link to={`/plots/${l.id}`} className={layout === 'row' ? 'listing-row' : 'listing-card'} aria-label={`${l.title}, ${priceRange(l.priceFrom, l.priceTo)}`}>
      <ListingMedia listing={l} />
      {body}
    </Link>
  );
}

export function ListingCardSkeleton() {
  return (
    <div className="listing-card" aria-hidden>
      <div className="listing-media skeleton" />
      <div className="listing-body">
        <div className="skeleton" style={{ height: 22, width: '50%' }} />
        <div className="skeleton" style={{ height: 14, width: '80%', marginTop: 8 }} />
        <div className="skeleton" style={{ height: 14, width: '60%', marginTop: 6 }} />
      </div>
    </div>
  );
}
