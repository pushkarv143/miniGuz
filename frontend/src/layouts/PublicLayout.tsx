import { useState } from 'react';
import { Link, NavLink, Outlet, useLocation } from 'react-router-dom';
import { useAuth } from '../auth/AuthContext';
import { Icon, Logo } from '../components/Icon';
import { Avatar } from '../components/ui';

/** Header shared by the public website and the customer area. */
export function SiteHeader() {
  const { user } = useAuth();
  const [open, setOpen] = useState(false);
  const location = useLocation();
  return (
    <header className="site-header">
      <div className="site-header-inner">
        <Link to="/" aria-label="MiniGaj home"><Logo /></Link>
        <nav className={`site-nav ${open ? 'open' : ''}`} aria-label="Main" onClick={() => setOpen(false)}>
          <NavLink to="/plots" className={location.pathname.startsWith('/plots') ? 'active' : ''}>Buy plots</NavLink>
          <NavLink to="/plots?plotType=AGRICULTURAL">Farm land</NavLink>
          <NavLink to="/plots?plotType=COMMERCIAL">Commercial</NavLink>
          <NavLink to="/sell">Sell your land</NavLink>
          <NavLink to="/property-care">Property care</NavLink>
        </nav>
        <div className="site-actions">
          {!user && <>
            <Link className="button ghost hide-sm" to="/login">Login / Sign up</Link>
            <Link className="button accent" to="/sell">Post property <span className="hide-sm">FREE</span></Link>
          </>}
          {user?.userType === 'CUSTOMER' && (
            <Link className="button ghost" to="/dashboard"><Avatar name={`${user.firstName} ${user.lastName ?? ''}`} /> <span className="hide-sm">My MiniGaj</span></Link>
          )}
          {user?.userType === 'BACK_OFFICE' && <Link className="button primary" to="/admin/dashboard"><Icon name="dashboard" /> Office</Link>}
          <button type="button" className="ghost icon-only menu-toggle" aria-label="Menu" onClick={() => setOpen(!open)}>
            <Icon name="menu" />
          </button>
        </div>
      </div>
    </header>
  );
}

export function SiteFooter() {
  return (
    <footer className="site-footer">
      <div className="container">
        <div className="cols">
          <div>
            <Logo light />
            <p style={{ marginTop: '0.8rem', maxWidth: 320 }}>
              Verified plots and farm land across India. Every listing passes a 32-point legal and site check
              before it goes live.
            </p>
          </div>
          <div>
            <h4>Buy</h4>
            <Link to="/plots?plotType=RESIDENTIAL">Residential plots</Link>
            <Link to="/plots?plotType=AGRICULTURAL">Agricultural land</Link>
            <Link to="/plots?plotType=COMMERCIAL">Commercial plots</Link>
            <Link to="/plots?plotType=INDUSTRIAL">Industrial land</Link>
          </div>
          <div>
            <h4>Sell & own</h4>
            <Link to="/sell">Sell your land</Link>
            <Link to="/property-care">Property care</Link>
            <Link to="/login">Login or sign up</Link>
          </div>
          <div>
            <h4>Company</h4>
            <Link to="/admin/login">Staff & agent login</Link>
            <a href="mailto:support@minigaj.in">support@minigaj.in</a>
            <a href="tel:+911800000000">1800-000-000 (toll free)</a>
          </div>
        </div>
        <div className="legal">
          <span>© {new Date().getFullYear()} MiniGaj. Land records are verified, not guaranteed; consult your lawyer before registry.</span>
          <span>Made in India</span>
        </div>
      </div>
    </footer>
  );
}

export function PublicLayout() {
  return (
    <div className="site">
      <SiteHeader />
      <main className="site-main"><Outlet /></main>
      <SiteFooter />
    </div>
  );
}
