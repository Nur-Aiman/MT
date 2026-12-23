import React from 'react';
import { render, screen, fireEvent, waitFor } from '@testing-library/react';
import '@testing-library/jest-dom';
import SabaqModal from './SabaqModal';

const lettersOnPage17 = [62, 57, 71, 121, 77, 69, 58];
// Synthetic text with the same letter counts and metadata as page 17.
const ayahs = lettersOnPage17.map((length, index) => ({
  surah: { number: 2, englishName: 'Al-Baqara' },
  numberInSurah: 106 + index,
  page: 17,
  text: 'ب'.repeat(length),
}));

const originalFetch = global.fetch;
afterEach(() => { global.fetch = originalFetch; });

test('page 17 sections 3–5 render verses 110–112 despite the old verse API failing', async () => {
  global.fetch = jest.fn(async (url) => {
    if (url.endsWith('/sabaqtracker/latest')) {
      return { ok: true, json: async () => ({
        chapter_number: 2, chapter_name: 'Al-Baqara', page: '17',
        section: '3,4,5', verse: '110 - 112', number_of_readings: 0,
      }) };
    }
    if (url.endsWith('/v1/page/17/quran-uthmani')) {
      return { ok: true, json: async () => ({ data: { ayahs } }) };
    }
    // Reproduce the production failure (HTTP 500 with a non-JSON body).
    return { ok: false, json: async () => { throw new SyntaxError('Server Error'); } };
  });

  render(<SabaqModal isOpen onClose={() => {}} userId={1} />);
  await screen.findByText(`${ayahs[4].text} — 110`);
  expect(screen.getByText(`${ayahs[5].text} — 111`)).toBeInTheDocument();
  expect(screen.getByText(`${ayahs[6].text} — 112`)).toBeInTheDocument();
  expect(screen.queryByText(/Failed to auto-populate/)).not.toBeInTheDocument();
  expect(screen.getByDisplayValue('110 - 112')).toBeInTheDocument();
  expect(screen.queryByText(`${ayahs[3].text} — 109`)).not.toBeInTheDocument();

  await waitFor(() => expect(screen.queryByText('Loading verses…')).not.toBeInTheDocument());
  fireEvent.click(screen.getByLabelText('Section 5'));
  await waitFor(() => expect(screen.getByDisplayValue('110 - 111')).toBeInTheDocument());
  expect(screen.queryByText(`${ayahs[6].text} — 112`)).not.toBeInTheDocument();
  expect(global.fetch.mock.calls.every(([url]) =>
    url.endsWith('/sabaqtracker/latest') || url.endsWith('/v1/page/17/quran-uthmani')
  )).toBe(true);
});
