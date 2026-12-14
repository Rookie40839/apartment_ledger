// Public site (WB4): "Open the app" links point at app.<this domain>, so the same files work on
// staging (a DuckDNS name) and production without a build step.
(function () {
  var host = location.host.replace(/^www\./, '');
  var app = location.protocol + '//app.' + host + '/';
  var links = document.querySelectorAll('a[data-app]');
  for (var i = 0; i < links.length; i++) links[i].href = app + (links[i].getAttribute('data-app') || '');
})();
