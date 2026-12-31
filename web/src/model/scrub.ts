/**
 * Removes private values from what is sent to Sentry. Page URLs can carry secrets in their query
 * string or fragment (`?invite=<secret>`, email sign-in codes), so only the origin and path are
 * kept. Kept free of the SDK so it can be tested.
 */

/** [url] without its query string, fragment and any Firebase installation ID; anything that isn't a URL is returned as it is. */
export function scrubUrl(url: string): string {
  const cut = url.search(/[?#]/);
  return scrubInstallation(cut < 0 ? url : url.slice(0, cut));
}

/** The address of this browser at Firebase, up to its installation ID, as the requests that register it for notifications have it */
const INSTALLATION_PATH = /(\/(?:registrations|installations)\/)[^/\s?#:"']+/g;

/** [text] without the Firebase installation IDs in the addresses in it. */
const scrubInstallation = (text: string): string => text.replace(INSTALLATION_PATH, '$1[installation]');

/** The parts of a Sentry event, breadcrumb or span that can hold a page URL, as far as this scrubs. */
interface WithUrls {
  request?: { url?: string; query_string?: unknown; headers?: Record<string, string>; cookies?: unknown };
  breadcrumbs?: { data?: Record<string, unknown> }[];
  data?: Record<string, unknown>;
  spans?: { data?: Record<string, unknown>; description?: string }[];
  contexts?: { trace?: { data?: Record<string, unknown> } };
}

/** Data fields that hold a URL, or a URL with a query string and fragment */
const URL_FIELDS = ['url', 'from', 'to', 'http.url', 'url.full', 'http.query', 'http.fragment', 'url.query', 'url.fragment'];

function scrubData(data: Record<string, unknown> | undefined): void {
  if (!data) return;
  for (const key of URL_FIELDS) {
    const value = data[key];
    if (key === 'http.query' || key === 'http.fragment' || key === 'url.query' || key === 'url.fragment') {
      delete data[key];
    } else if (typeof value === 'string') {
      data[key] = scrubUrl(value);
    }
  }
}

/** Strips query strings and fragments from every URL in an error or transaction event, in place. */
export function scrubEvent<T extends WithUrls>(event: T): T {
  const request = event.request;
  if (request) {
    if (request.url) request.url = scrubUrl(request.url);
    delete request.query_string;
    delete request.cookies;
    if (request.headers) {
      for (const name of Object.keys(request.headers)) {
        if (name.toLowerCase() === 'referer') request.headers[name] = scrubUrl(request.headers[name]);
      }
    }
  }
  for (const breadcrumb of event.breadcrumbs ?? []) scrubData(breadcrumb.data);
  for (const span of event.spans ?? []) {
    scrubData(span.data);
    if (span.description) span.description = scrubDescription(span.description);
  }
  scrubData(event.contexts?.trace?.data);
  return event;
}

/** Strips private values from a breadcrumb, in place. */
export function scrubBreadcrumb<T extends { data?: Record<string, unknown> }>(breadcrumb: T): T {
  scrubData(breadcrumb.data);
  return breadcrumb;
}

/** A span description like `GET https://host/path?query`: the URL part without its query string. */
function scrubDescription(description: string): string {
  return scrubInstallation(description.replace(/(https?:\/\/[^\s?#]*)[?#]\S*/g, '$1'));
}

/** A span as the SDK streams it, as far as this scrubs */
interface StreamedSpan {
  name: string;
  attributes?: Record<string, unknown>;
}

/** Strips query strings, fragments and who the user is from a span, in place. */
export function scrubSpan<T extends StreamedSpan>(span: T): T {
  scrubData(span.attributes);
  span.name = scrubDescription(span.name);
  removeUser(span.attributes);
  return span;
}

/** Strips who the user is from a metric, in place. */
export function scrubMetric<T extends { attributes?: Record<string, unknown> }>(metric: T): T {
  removeUser(metric.attributes);
  return metric;
}

/** Removes the attributes the SDK puts the user in (`user.id`, `user.email`, ...) */
function removeUser(attributes: Record<string, unknown> | undefined): void {
  for (const key of Object.keys(attributes ?? {})) {
    if (key.startsWith('user.')) delete attributes![key];
  }
}

/** A Firestore path up to the account ID in it, as Firestore's warnings and errors quote it (the app's `ErrorReports.ACCOUNT_PATH`) */
const ACCOUNT_PATH = /\b((?:entitlements|users|notificationSettings|notes|ratings|reviewPrompts|stripeCustomers|(?:tabs|playlists)\/[^/\s]+\/(?:edits|access))\/)[^/\s,;:)\]'"]+/g;

/** [text] without the account IDs in Firestore paths, any of [accountIds], and Firebase installation IDs in addresses. */
export function scrubAccountIds(text: string, accountIds: Iterable<string>): string {
  let scrubbed = scrubInstallation(text).replace(ACCOUNT_PATH, '$1[account]');
  for (const id of accountIds) scrubbed = scrubbed.replaceAll(id, '[account]');
  return scrubbed;
}
