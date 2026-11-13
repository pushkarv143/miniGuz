import { useState } from 'react';
import { Link, useNavigate } from 'react-router-dom';
import { plotApi } from '../../api/business';
import { useAuth } from '../../auth/AuthContext';
import { Icon } from '../../components/Icon';
import { EmptyState, ErrorAlert, PageHeader, Pagination, Spinner, Stat } from '../../components/ui';
import { useApiData } from '../../hooks/useApiData';
import { useNames } from '../../hooks/useNames';
import { area, areaWithUnit, humanize, inrShort, place, relative } from '../../lib/format';

/** Plots waiting for a reviewer, oldest first. */
export function VerificationQueuePage() {
  const navigate = useNavigate();
  const { user } = useAuth();
  const [page, setPage] = useState(0);
  const { data, error, loading } = useApiData(() => plotApi.reviewQueue(page), [page]);
  const name = useNames(data?.content.flatMap((p) => [p.ownerUserId, p.registeredByUserId]) ?? []);
  const mine = data?.content.filter((p) => p.ownerUserId === user?.id || p.registeredByUserId === user?.id).length ?? 0;

  return (
    <section>
      <PageHeader title="Verification desk"
        subtitle="Check the documents and the 32-point land checklist, then approve or send the plot back. You can’t verify a plot you registered." />
      {data && (
        <div className="stat-grid">
          <Stat icon="shield" label="Waiting for review" value={data.totalElements} attention={data.totalElements > 0} />
          <Stat icon="clock" label="Oldest submission" value={data.content[0] ? relative(data.content[0].createdAt).replace(' ago', '') : '—'}
            hint="registered this long ago" />
          {mine > 0 && <Stat icon="user" label="Registered by you" value={mine} hint="another reviewer must take these" />}
        </div>
      )}
      <ErrorAlert error={error} />
      {loading && !data && <Spinner />}
      {data && data.content.length === 0 && (
        <EmptyState icon="checkCircle" title="All caught up">No plot is waiting for verification right now.</EmptyState>
      )}
      {data && data.content.length > 0 && (
        <>
          <div className="table-wrap">
            <table>
              <thead><tr><th>Plot</th><th>Location</th><th>Area</th><th>Asking</th><th>Owner</th><th>Registered by</th><th>Waiting</th><th /></tr></thead>
              <tbody>
                {data.content.map((p) => {
                  const own = p.ownerUserId === user?.id || p.registeredByUserId === user?.id;
                  return (
                    <tr key={p.id} className="clickable" onClick={() => navigate(`/admin/plots/${p.id}`)}>
                      <td><Link to={`/admin/plots/${p.id}`} className="strong" onClick={(e) => e.stopPropagation()}>{p.plotCode}</Link>
                        <span className="sub">{p.title ?? humanize(p.plotType)}</span></td>
                      <td>{place(p.village, p.district)}<span className="sub">{p.state}</span></td>
                      <td className="nowrap">{areaWithUnit(p.area, p.areaUnit)}<span className="sub">{area(p.areaSqM)}</span></td>
                      <td>{inrShort(p.askingPrice)}</td>
                      <td>{name(p.ownerUserId)}</td>
                      <td>{p.registeredByUserId ? name(p.registeredByUserId) : <span className="muted">Online</span>}</td>
                      <td className="nowrap"><Icon name="clock" size={13} /> {relative(p.createdAt)}</td>
                      <td>{own ? <span className="badge tone-grey plain">Yours</span>
                        : <span className="button sm primary">Review <Icon name="chevronRight" size={14} /></span>}</td>
                    </tr>
                  );
                })}
              </tbody>
            </table>
          </div>
          <Pagination page={data} onPage={setPage} />
        </>
      )}
    </section>
  );
}
