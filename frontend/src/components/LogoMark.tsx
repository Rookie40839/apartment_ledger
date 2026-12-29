// The ApartmentLedger symbol: an open account book whose two pages are two apartment blocks.
// The holes are cut out, so whatever is behind the symbol shows through its windows.
// Same drawing as public/favicon.svg and mobile/lib/shared/logo_mark.dart.
export function LogoMark({ className = 'w-full h-full' }: { className?: string }) {
  return (
    <svg viewBox="0 0 100 100" className={className} aria-hidden="true">
      <path
        fill="#fff"
        fillRule="evenodd"
        d="M6 10 46 24V94L6 80ZM17 30 35 36.3V48.3L17 42ZM17 52 35 58.3V70.3L17 64ZM94 28 54 42V94L94 80Z"
      />
      <path fill="#D9C27A" d="M63 59 85 51.3V63.3L63 71Z" />
    </svg>
  );
}
