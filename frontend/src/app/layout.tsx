import type { Metadata } from "next";
import "./globals.css";

export const metadata: Metadata = {
  title: "Message Delivery",
  description: "Submit a Message for Delivery.",
};

// System fonts only: no font download at build time, so offline and
// container builds behave the same.
export default function RootLayout({ children }: LayoutProps<"/">) {
  return (
    <html lang="en" className="h-full antialiased">
      <body className="min-h-full flex flex-col bg-white font-sans text-zinc-900 dark:bg-zinc-950 dark:text-zinc-100">{children}</body>
    </html>
  );
}
