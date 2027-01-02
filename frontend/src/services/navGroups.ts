export interface NavLinkItem {
  to: string;
  label: string;
  /** The pill category this page sits under. Left out: reached another way (the bell). */
  group?: string;
}

/** The account button's menu; not one of the pill's categories. */
export const ACCOUNT_GROUP = 'Account';

export interface NavGroup<T extends NavLinkItem> {
  label: string;
  items: T[];
}

/** The pill's categories in the order they first appear. A category with no pages left is not there. */
export const navGroups = <T extends NavLinkItem>(items: readonly T[]): NavGroup<T>[] => {
  const groups: NavGroup<T>[] = [];
  for (const item of items) {
    if (!item.group || item.group === ACCOUNT_GROUP) continue;
    const found = groups.find((g) => g.label === item.group);
    if (found) found.items.push(item);
    else groups.push({ label: item.group, items: [item] });
  }
  return groups;
};

/** The page the address belongs to, including its detail pages (/admin/helpdesk/42 is Helpdesk). */
export const activeNavItem = <T extends NavLinkItem>(items: readonly T[], pathname: string): T | undefined =>
  items.find((i) => pathname === i.to || pathname.startsWith(`${i.to}/`));
