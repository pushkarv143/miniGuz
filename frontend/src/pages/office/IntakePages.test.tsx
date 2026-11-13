import { screen, waitFor } from '@testing-library/react';
import userEvent from '@testing-library/user-event';
import { Route, Routes } from 'react-router-dom';
import { afterEach, beforeEach, describe, expect, it, vi } from 'vitest';
import { directoryApi, listingApi, plotApi, type PlotDetail } from '../../api/business';
import { makeUser, renderWithAuth } from '../../test/renderWithAuth';
import { CreateListingCard, PlotWorkspacePage } from './PlotsPages';

function plot(overrides: Partial<PlotDetail> = {}, status: PlotDetail['summary']['status'] = 'KYC_SUBMITTED'): PlotDetail {
  return {
    summary: {
      id: 'p-1', plotCode: 'PLT-26-000001', status, title: 'Corner plot, Sanganer', plotType: 'RESIDENTIAL', area: 200,
      areaUnit: 'GAJ', areaSqM: 167.23, village: 'Sanganer', district: 'Jaipur', state: 'Rajasthan', askingPrice: 3600000,
      ownerUserId: 5, registeredByUserId: 7, onboardType: 'ASSISTED', createdAt: '2026-10-20T10:00:00Z',
    },
    cornerPlot: false, khasraNumber: '1234/5', missingDocuments: [],
    documents: ['SALE_DEED', 'REGISTRY', 'IDENTITY_PROOF', 'ADDRESS_PROOF'].map((type, i) => ({
      id: i + 1, type: type as never, fileName: `${type}.pdf`, contentType: 'application/pdf', sizeBytes: 2048, status: 'ACCEPTED' as const,
    })),
    media: [], history: [{ to: 'DRAFT', at: '2026-10-20T10:00:00Z' }, { from: 'DRAFT', to: status, at: '2026-10-21T10:00:00Z' }],
    checks: [{ code: 'TITLE_CLEAR', label: 'Title is clear', mandatory: true }],
    ...overrides,
  };
}

const reviewer = makeUser({ id: 99, userType: 'BACK_OFFICE', roles: ['PROPERTY_MANAGER'],
  permissions: ['PROPERTY_APPROVE', 'PROPERTY_UPDATE'] });

describe('Office land intake', () => {
  beforeEach(() => {
    vi.spyOn(directoryApi, 'names').mockResolvedValue([]);
  });
  afterEach(() => vi.restoreAllMocks());

  it('keeps Approve disabled until the mandatory checks pass', async () => {
    const pending = plot();
    const passed = plot({ checks: [{ code: 'TITLE_CLEAR', label: 'Title is clear', mandatory: true, result: 'PASS' }] });
    vi.spyOn(plotApi, 'get').mockResolvedValueOnce(pending).mockResolvedValue(passed);
    vi.spyOn(plotApi, 'checks').mockResolvedValue([
      { code: 'TITLE_CLEAR', label: 'Title is clear', mandatory: true, canBeNotApplicable: false },
      { code: 'LAWYER_VERIFIED', label: 'Verified by a lawyer', mandatory: false, canBeNotApplicable: true },
    ]);
    const check = vi.spyOn(plotApi, 'check').mockResolvedValue(passed);

    renderWithAuth(<Routes><Route path="/admin/plots/:id" element={<PlotWorkspacePage />} /></Routes>,
      { route: '/admin/plots/p-1', user: reviewer });

    const approve = await screen.findByRole('button', { name: /Approve plot/ });
    expect(approve).toBeDisabled();
    expect(screen.getByText('0 of 1 mandatory checks passed')).toBeInTheDocument();

    const row = await screen.findByTestId('check-TITLE_CLEAR');
    await userEvent.click(row.querySelector('button')!);
    expect(check).toHaveBeenCalledWith('p-1', 'TITLE_CLEAR', 'PASS');
    await waitFor(() => expect(screen.getByRole('button', { name: /Approve plot/ })).toBeEnabled());
    expect(screen.getByText('1 of 1 mandatory checks passed')).toBeInTheDocument();
  });

  it('tells the registrar that another reviewer must verify', async () => {
    vi.spyOn(plotApi, 'get').mockResolvedValue(plot());
    renderWithAuth(<Routes><Route path="/admin/plots/:id" element={<PlotWorkspacePage />} /></Routes>,
      { route: '/admin/plots/p-1', user: { ...reviewer, id: 7 } });
    expect(await screen.findByText(/another reviewer must verify it/)).toBeInTheDocument();
    expect(screen.queryByRole('button', { name: /Approve plot/ })).not.toBeInTheDocument();
  });

  it('converts unit areas from gaj to square metres when creating a shared listing', async () => {
    const create = vi.spyOn(listingApi, 'create').mockResolvedValue({
      listing: { id: 'l-1', listingCode: 'LST-26-000001' }, plotId: 'p-1', plotCode: 'PLT-26-000001', sellerUserId: 5,
    } as never);
    renderWithAuth(<CreateListingCard plot={plot({}, 'VERIFIED')} />, { user: reviewer });

    await userEvent.click(screen.getByRole('button', { name: 'Split into units' }));
    await userEvent.type(screen.getByLabelText('Unit 1 price'), '1800000');
    await userEvent.type(screen.getByLabelText('Unit 2 price'), '1900000');
    await userEvent.click(screen.getByRole('button', { name: 'Create draft listing' }));

    expect(create).toHaveBeenCalledWith(expect.objectContaining({
      plotId: 'p-1', saleMode: 'SHARED', tokenPercent: 10,
      units: [
        { label: 'Unit 1', areaSqM: 83.61, price: 1800000 },
        { label: 'Unit 2', areaSqM: 83.61, price: 1900000 },
      ],
    }));
  });
});
