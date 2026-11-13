import { screen, waitFor } from '@testing-library/react';
import userEvent from '@testing-library/user-event';
import { Route, Routes } from 'react-router-dom';
import { afterEach, beforeEach, describe, expect, it, vi } from 'vitest';
import { bookingApi, directoryApi, financeApi, listingApi, plotApi, type Booking } from '../../api/business';
import { makeUser, renderWithAuth } from '../../test/renderWithAuth';
import { BookingDeskPage } from './BookingsPages';
import { OfficeDashboardPage } from './DashboardPage';

const HELD: Booking = {
  id: 'b-1', bookingNo: 'BKG-26-000001', status: 'HELD', listingId: 'l-1', listingCode: 'LST-26-000001',
  listingTitle: 'Plots in Sanganer', unitId: 1, unitNo: 1, unitLabel: 'East half', unitAreaSqM: 80, unitPrice: 900000,
  tokenAmount: 90000, amountPaid: 0, balanceDue: 900000, buyerUserId: 7, agentUserId: 3,
  holdExpiresAt: new Date(Date.now() + 10 * 60_000).toISOString(), createdAt: new Date().toISOString(),
  events: [{ type: 'HELD', to: 'HELD', actorUserId: 3, at: new Date().toISOString() }],
};
const emptyPage = { content: [], page: 0, size: 20, totalElements: 0, totalPages: 0 };

describe('Office sales screens', () => {
  beforeEach(() => {
    vi.spyOn(directoryApi, 'names').mockResolvedValue([{ id: 7, name: 'Kamla Devi', userType: 'CUSTOMER' }]);
  });
  afterEach(() => vi.restoreAllMocks());

  it('records a counter payment, defaulting to the token while the unit is held', async () => {
    vi.spyOn(bookingApi, 'get').mockResolvedValue(HELD);
    vi.spyOn(bookingApi, 'payments').mockResolvedValue([]);
    const pay = vi.spyOn(bookingApi, 'payAtCounter').mockResolvedValue({
      id: 'p-1', paymentNo: 'PAY-26-000001', bookingId: 'b-1', amount: 90000, status: 'SUCCEEDED', provider: 'counter',
      providerOrderId: 'ctr_1', createdAt: new Date().toISOString(),
    });
    renderWithAuth(
      <Routes><Route path="/admin/bookings/:id" element={<BookingDeskPage />} /></Routes>,
      { route: '/admin/bookings/b-1', user: makeUser({ userType: 'BACK_OFFICE', roles: ['FINANCE_EXECUTIVE'],
        permissions: ['BOOKING_VIEW', 'PAYMENT_VIEW', 'PAYMENT_CREATE'] }) },
    );

    const amount = await screen.findByLabelText(/Amount/);
    expect(amount).toHaveValue(90000);
    await userEvent.selectOptions(screen.getByLabelText('Method'), 'UPI');
    await userEvent.type(screen.getByLabelText(/Reference/), 'UTR123456');
    await userEvent.click(screen.getByRole('button', { name: /Record ₹90,000/ }));

    await waitFor(() => expect(pay).toHaveBeenCalledTimes(1));
    expect(pay).toHaveBeenCalledWith('b-1', { amount: 90000, method: 'UPI', reference: 'UTR123456' }, expect.stringMatching(/^ctr-/));
    expect(screen.queryByRole('button', { name: 'Cancel booking' })).not.toBeInTheDocument(); // no BOOKING_CANCEL
  });

  it('shows only the work tiles the user holds permissions for', async () => {
    vi.spyOn(listingApi, 'leads').mockResolvedValue({ ...emptyPage, totalElements: 4 });
    const queue = vi.spyOn(plotApi, 'reviewQueue');
    const refunds = vi.spyOn(financeApi, 'pendingRefunds');
    renderWithAuth(<OfficeDashboardPage />, {
      route: '/admin/dashboard',
      user: makeUser({ userType: 'BACK_OFFICE', roles: ['MARKETING_EXECUTIVE'], firstName: 'Priya',
        permissions: ['LEAD_VIEW', 'LEAD_CREATE', 'PROPERTY_VIEW'] }),
    });

    expect(await screen.findByText('New leads')).toBeInTheDocument();
    expect(await screen.findByText('4')).toBeInTheDocument();
    expect(screen.getByText(/Priya/)).toBeInTheDocument();
    expect(screen.getByRole('link', { name: /Log a lead/ })).toBeInTheDocument();
    expect(screen.queryByText('Plots to verify')).not.toBeInTheDocument();
    expect(screen.queryByText('Refunds to approve')).not.toBeInTheDocument();
    expect(screen.queryByRole('link', { name: /Book for customer/ })).not.toBeInTheDocument();
    expect(queue).not.toHaveBeenCalled();
    expect(refunds).not.toHaveBeenCalled();
  });
});
