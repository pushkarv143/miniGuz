import { Link } from 'react-router-dom';

export function ForbiddenPage({ message }: { message?: string }) {
  return (
    <section className="error-page" aria-labelledby="forbidden-title">
      <h1 id="forbidden-title">403 · Access denied</h1>
      <p>{message ?? 'You do not have permission to view this page.'}</p>
      <Link to="/">Go to the home page</Link>
    </section>
  );
}

export function NotFoundPage() {
  return (
    <section className="error-page">
      <h1>404 · Page not found</h1>
      <Link to="/">Go to the home page</Link>
    </section>
  );
}
