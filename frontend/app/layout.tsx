import type { Metadata, Viewport } from "next";
import { ServiceWorker } from "@/components/ServiceWorker";
import "./globals.css";

export const metadata: Metadata = {
  title: "Krikbuzz Live",
  description: "A live cricket match centre: every ball as it happens, over predictions, chat and questions.",
};

export const viewport: Viewport = { width: "device-width", initialScale: 1, themeColor: "#fbf1d8" };

export default function RootLayout({ children }: LayoutProps<"/">) {
  return (
    <html lang="en">
      <body className="min-h-dvh antialiased">
        {children}
        <ServiceWorker />
      </body>
    </html>
  );
}
