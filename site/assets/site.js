// Public site. "Open the app" links point at app.<this domain>, so the same files work on staging (a
// DuckDNS name) and production without a build step. Also runs the page motion: entrances as
// sections scroll in, and numbers that count up. Both are skipped when reduced motion is asked for.
(function () {
  var host = location.host.replace(/^www\./, '');
  var app = location.protocol + '//app.' + host + '/';
  var links = document.querySelectorAll('a[data-app]');
  for (var i = 0; i < links.length; i++) links[i].href = app + (links[i].getAttribute('data-app') || '');

  var reduced = window.matchMedia && window.matchMedia('(prefers-reduced-motion: reduce)').matches;
  if (reduced || !('IntersectionObserver' in window)) return;
  document.documentElement.classList.add('js');

  var rupees = function (n) { return '\u20B9' + Math.round(n).toLocaleString('en-IN'); };
  var countUp = function (el) {
    var target = Number(el.getAttribute('data-count')) || 0;
    var money = el.getAttribute('data-format') === 'rupees';
    var start = null;
    var step = function (t) {
      if (start === null) start = t;
      var p = Math.min(1, (t - start) / 1100);
      var v = target * (1 - Math.pow(1 - p, 3));
      el.textContent = money ? rupees(v) : String(Math.round(v));
      if (p < 1) requestAnimationFrame(step);
    };
    requestAnimationFrame(step);
  };

  var seen = new IntersectionObserver(function (entries) {
    entries.forEach(function (e) {
      if (!e.isIntersecting) return;
      e.target.classList.add('in');
      var nums = e.target.querySelectorAll('[data-count]');
      for (var j = 0; j < nums.length; j++) countUp(nums[j]);
      seen.unobserve(e.target);
    });
  }, { threshold: 0.15 });
  var items = document.querySelectorAll('.reveal');
  for (var k = 0; k < items.length; k++) seen.observe(items[k]);
})();
