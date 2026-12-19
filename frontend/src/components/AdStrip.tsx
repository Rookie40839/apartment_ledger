import React, { useEffect, useState } from 'react';
import { useLocation } from 'react-router-dom';
import api from '../services/api';
import { adScreenFor, safeAdLink } from '../services/ads';
import { initialsOf } from '../services/format';

// The prototype's logo tiles for ads without a picture: amber or green, picked by the title.
const TILE_COLOURS = ['#B0650F', '#1B8562', '#B0650F', '#2D5B8C'];
const tileColour = (title: string) => TILE_COLOURS[[...title].reduce((a, c) => a + c.charCodeAt(0), 0) % TILE_COLOURS.length];

interface Ad {
  id: string;
  title: string;
  body?: string | null;
  imageUrl?: string | null;
  linkUrl?: string | null;
}

/**
 * WB4 (DS2): one house ad from GET /api/v1/ads, labelled "AD". It takes no space while loading, when
 * there is no ad (204), on an error, and on ad-free pages, so it never leaves an empty gap.
 */
export const AdStrip: React.FC<{ placement: 'TOP' | 'BOTTOM' }> = ({ placement }) => {
  const { pathname } = useLocation();
  const screen = adScreenFor(pathname);
  const [ad, setAd] = useState<Ad | null>(null);

  useEffect(() => {
    setAd(null);
    if (!screen) return;
    let live = true;
    api
      .get<Ad | ''>('/ads', { params: { placement, screen } })
      .then((r) => { if (live) setAd(r.status === 200 && r.data ? r.data : null); })
      .catch(() => { /* no ad on an error */ });
    return () => { live = false; };
  }, [placement, screen]);

  if (!ad) return null;
  const link = safeAdLink(ad.linkUrl);
  const inner = (
    <>
      <span className="font-mono text-[10px] text-[var(--color-text-muted)] bg-[var(--color-page)] rounded-md px-1.5 py-0.5">AD</span>
      {ad.imageUrl ? (
        <img src={ad.imageUrl} alt="" className="w-10 h-10 rounded-[10px] object-cover" onError={(e) => { e.currentTarget.style.display = 'none'; }} />
      ) : (
        <span aria-hidden="true" className="w-10 h-10 shrink-0 rounded-[10px] grid place-items-center text-white text-[13px] font-bold" style={{ background: tileColour(ad.title) }}>
          {initialsOf(ad.title)}
        </span>
      )}
      <span className="min-w-0">
        <span className="block text-sm font-semibold text-[var(--color-text)] truncate">{ad.title}</span>
        {ad.body && <span className="block text-xs text-[var(--color-text-muted)] truncate">{ad.body}</span>}
      </span>
    </>
  );
  const cls = 'al-enter flex items-center gap-3 px-3.5 py-3 rounded-[14px] border border-dashed border-[var(--color-neutral-300)] bg-[var(--color-surface)]/80';
  return (
    <aside aria-label="Advertisement" className={placement === 'TOP' ? 'mb-5' : 'mt-6'}>
      {link ? (
        <a href={link} target="_blank" rel="noopener noreferrer sponsored" className={`${cls} hover:bg-[var(--color-action-soft)]`}>{inner}</a>
      ) : (
        <div className={cls}>{inner}</div>
      )}
    </aside>
  );
};
