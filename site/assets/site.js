// Public site. "Open the app" links point at app.<this domain>, so the same files work on staging (a
// DuckDNS name) and production without a build step. Also runs the page motion: entrances as
// sections scroll in, and the home page's windows lighting up. Both are skipped when reduced motion is asked for.
(function () {
  var host = location.host.replace(/^www\./, '');
  var app = location.protocol + '//app.' + host + '/';
  var links = document.querySelectorAll('a[data-app]');
  for (var i = 0; i < links.length; i++) links[i].href = app + (links[i].getAttribute('data-app') || '');

  var reduced = window.matchMedia && window.matchMedia('(prefers-reduced-motion: reduce)').matches;
  if (reduced || !('IntersectionObserver' in window)) return;
  document.documentElement.classList.add('js');

  var seen = new IntersectionObserver(function (entries) {
    entries.forEach(function (e) {
      if (!e.isIntersecting) return;
      e.target.classList.add('in');
      seen.unobserve(e.target);
    });
  }, { threshold: 0.15 });
  var items = document.querySelectorAll('.reveal');
  for (var k = 0; k < items.length; k++) seen.observe(items[k]);

  // The page arrives with the building finished. Go back to 9 lit and light the rest one by one, in
  // the same scattered order as the web app's LitBuilding.
  var count = document.getElementById('paid');
  var windows = document.querySelectorAll('.windows i');
  if (!count || !windows.length) return;
  var paid = 9;
  var show = function () {
    for (var w = 0; w < windows.length; w++) windows[w].classList.toggle('on', (w * 23 + 11) % windows.length < paid);
    count.textContent = String(paid);
  };
  show();
  var building = new IntersectionObserver(function (entries) {
    if (!entries[0].isIntersecting) return;
    building.disconnect();
    var timer = setInterval(function () {
      paid += 1;
      show();
      if (paid >= 41) clearInterval(timer);
    }, 130);
  }, { threshold: 0.2 });
  building.observe(document.querySelector('.tower'));
})();
