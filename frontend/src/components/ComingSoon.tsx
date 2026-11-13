/** Placeholder for business modules whose backend API does not exist yet. */
export function ComingSoon({ title, permission, description }: { title: string; permission?: string; description: string }) {
  return (
    <section>
      <h1>{title}</h1>
      <div className="alert alert-info">
        <p>{description}</p>
        <p className="muted">
          The backend API for this module has not been built yet.
          {permission && <> Access is already wired to the <code>{permission}</code> permission.</>}
        </p>
      </div>
    </section>
  );
}
