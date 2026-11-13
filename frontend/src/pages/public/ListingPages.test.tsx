import { screen } from '@testing-library/react';
import userEvent from '@testing-library/user-event';
import { Route, Routes } from 'react-router-dom';
import { afterEach, describe, expect, it, vi } from 'vitest';
import { bookingApi, listingApi, type Listing } from '../../api/business';
import { makeUser, renderWithAuth } from '../../test/renderWithAuth';
import { ListingPage } from './ListingPage';
import { SearchPage } from './SearchPage';

const LISTING: Listing = {
  id: 'l-1', listingCode: 'LST-26-000001', status: 'PUBLISHED', saleMode: 'SHARED', title: 'Plots in Sanganer',
  plotType: 'RESIDENTIAL', areaSqM: 160, village: 'Sanganer', district: 'Jaipur', state: 'Rajasthan', tokenPercent: 10,
  priceFrom: 900000, priceTo: 950000, unitsTotal: 2, unitsAvailable: 1, mediaIds: [],
  units: [
    { id: 1, unitNo: 1, label: 'East half', areaSqM: 80, price: 900000, status: 'AVAILABLE' },
    { id: 2, unitNo: 2, label: 'West half', areaSqM: 80, price: 950000, status: 'BOOKED' },
  ],
};
const page = { content: [LISTING], page: 0, size: 12, totalElements: 1, totalPages: 1 };

describe('Public search', () => {
  afterEach(() => vi.restoreAllMocks());

  it('searches listings from the URL and shows prices in lakh', async () => {
    const search = vi.spyOn(listingApi, 'search').mockResolvedValue(page);
    renderWithAuth(<Routes><Route path="/plots" element={<SearchPage />} /></Routes>, { route: '/plots?plotType=RESIDENTIAL' });
    expect(await screen.findByText('Plots in Sanganer')).toBeInTheDocument();
    expect(screen.getByText(/₹9 L – ₹9\.5 L/)).toBeInTheDocument();
    expect(search).toHaveBeenLastCalledWith(expect.objectContaining({ plotType: 'RESIDENTIAL', sort: 'newest' }));

    await userEvent.type(screen.getByRole('searchbox'), 'sanganer');
    await userEvent.click(screen.getByRole('button', { name: 'Search' }));
    expect(search).toHaveBeenLastCalledWith(expect.objectContaining({ q: 'sanganer', sort: 'relevance', plotType: 'RESIDENTIAL' }));
  });
});

describe('Listing page', () => {
  afterEach(() => vi.restoreAllMocks());

  it('books only available units, and only with the booking permission', async () => {
    vi.spyOn(listingApi, 'get').mockResolvedValue(LISTING);
    const book = vi.spyOn(bookingApi, 'book').mockResolvedValue({ id: 'b-1' } as never);
    renderWithAuth(
      <Routes>
        <Route path="/plots/:id" element={<ListingPage />} />
        <Route path="/bookings/:id" element={<h1>Booking page</h1>} />
      </Routes>,
      { route: '/plots/l-1', user: makeUser({ permissions: ['PROPERTY_VIEW', 'BOOKING_CREATE'] }) },
    );
    const buttons = await screen.findAllByRole('button', { name: 'Book' });
    expect(buttons).toHaveLength(1); // the booked unit has no button
    await userEvent.click(buttons[0]!);
    expect(book).toHaveBeenCalledWith('l-1', 1, '');
    expect(await screen.findByRole('heading', { name: 'Booking page' })).toBeInTheDocument();
  });

  it('sends visitors to the login page and back', async () => {
    vi.spyOn(listingApi, 'get').mockResolvedValue(LISTING);
    renderWithAuth(
      <Routes>
        <Route path="/plots/:id" element={<ListingPage />} />
        <Route path="/login" element={<h1>Customer login</h1>} />
      </Routes>,
      { route: '/plots/l-1', user: null },
    );
    expect(screen.queryByRole('button', { name: 'Book' })).not.toBeInTheDocument();
    await userEvent.click(await screen.findByRole('button', { name: 'Login to book' }));
    expect(await screen.findByRole('heading', { name: 'Customer login' })).toBeInTheDocument();
  });
});
