/// Text for the unread badge on the top bar's bell (shared/app_top_bar.dart).
/// "0" hides the badge; large counts are capped so the badge stays small.
String badgeText(int unread) => unread > 99 ? '99+' : '$unread';
