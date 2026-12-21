export type Link = { text: string; href: string };

export type Part = string | Link;

export type SiteConfig = {
  name: string;
  repo: string;
  title: string;
  description: string;
  headline: { before: string; mark: string; after: string };
  lead: string;
  minAndroid: string;
  themeColor: { light: string; dark: string };
  screen: { src: string; alt: string; width: number; height: number } | null;
  demo: { title: string; caption: string; video: string; poster: string; width: number; height: number } | null;
  features: { title: string; items: { name: string; text: string; icon: string }[]; aside: Part[] | null };
  privacy: {
    title: string;
    intro: string;
    services: { name: string; href: string; use: string; sent: string }[];
    outro: Part[];
  } | null;
  install: string[];
  closing: string;
  footer: { license: Part[]; links: Link[]; credits: Part[][] };
};

export const site: SiteConfig = {
  name: "Velin",
  repo: "kacigaya/velin",
  title: "Velin: a mail client for Tuta on Android",
  description:
    "A native, open-source Android mail client for Tuta. End-to-end encryption from the Tuta Rust SDK. No analytics, no crash telemetry.",
  headline: { before: "A ", mark: "native", after: " Android mail client for Tuta." },
  lead: "Read, sort, and answer your Tuta mail in a native Android app. Open source, end-to-end encrypted, no analytics, no crash telemetry.",
  minAndroid: "Android 8.0 or later",
  themeColor: { light: "#faf8ff", dark: "#121318" },
  screen: {
    src: "screen.jpg",
    alt: "The Velin inbox: unread mail from Lena Fischer and Rail Europe above read mail, with Unread and Attachments filters and a Compose button.",
    width: 564,
    height: 1222,
  },
  demo: {
    title: "Read, sort, reply.",
    video: "demo.mp4",
    poster: "demo-poster.webp",
    width: 1280,
    height: 720,
    caption: "The inbox, blocked remote images, the encrypted composer, and two panes on a tablet.",
  },
  features: {
    title: "What it does",
    items: [
      {
        name: "Tuta encryption",
        text: "Velin keeps the Tuta encryption model without changes. The cryptography comes from the Tuta Rust SDK, compiled to native code. Two-factor sign-in with TOTP works.",
        icon: "M240-80q-33 0-56.5-23.5T160-160v-400q0-33 23.5-56.5T240-640h40v-80q0-83 58.5-141.5T480-920q83 0 141.5 58.5T680-720v80h40q33 0 56.5 23.5T800-560v400q0 33-23.5 56.5T720-80H240Zm0-80h480v-400H240v400Zm240-120q33 0 56.5-23.5T560-360q0-33-23.5-56.5T480-440q-33 0-56.5 23.5T400-360q0 33 23.5 56.5T480-280ZM360-640h240v-80q0-50-35-85t-85-35q-50 0-85 35t-35 85v80ZM240-160v-400 400Z",
      },
      {
        name: "Safe HTML mail",
        text: "Velin removes scripts, unsafe tags, and external CSS. Remote images and tracking pixels stay blocked until you allow them for that mail.",
        icon: "M480-84q-7 0-13-1t-12-3q-135-45-215-166.5T160-516v-189q0-25 14.5-45t37.5-29l240-90q14-5 28-5t28 5l240 90q23 9 37.5 29t14.5 45v189q0 140-80 261.5T505-88q-6 2-12 3t-13 1Zm0-80q104-33 172-132t68-220v-189l-240-90-240 90v189q0 121 68 220t172 132Zm0-316Z",
      },
      {
        name: "Sort your mail",
        text: "Mark mail as read or unread. Archive, move, delete, and label it. Mail stays in date order, and unread mail stands out.",
        icon: "M160-240q-17 0-28.5-11.5T120-280q0-17 11.5-28.5T160-320h160q17 0 28.5 11.5T360-280q0 17-11.5 28.5T320-240H160Zm0-200q-17 0-28.5-11.5T120-480q0-17 11.5-28.5T160-520h400q17 0 28.5 11.5T600-480q0 17-11.5 28.5T560-440H160Zm0-200q-17 0-28.5-11.5T120-680q0-17 11.5-28.5T160-720h640q17 0 28.5 11.5T840-680q0 17-11.5 28.5T800-640H160Z",
      },
      {
        name: "Write and reply",
        text: "Save drafts. Reply, forward, and send confidential mail to other Tuta users. Mail to other providers is not available yet.",
        icon: "M200-200h57l391-391-57-57-391 391v57Zm-40 80q-17 0-28.5-11.5T120-160v-97q0-16 6-30.5t17-25.5l505-504q12-11 26.5-17t30.5-6q16 0 31 6t26 18l55 56q12 11 17.5 26t5.5 30q0 16-5.5 30.5T817-647L313-143q-11 11-25.5 17t-30.5 6h-97Zm600-584-56-56 56 56Zm-141 85-28-29 57 57-29-28Z",
      },
      {
        name: "Offline mail",
        text: "Saved mail stays on your device, encrypted with an Android Keystore key. Velin updates it when you connect again.",
        icon: "M320-280h320q17 0 28.5-11.5T680-320q0-17-11.5-28.5T640-360H320q-17 0-28.5 11.5T280-320q0 17 11.5 28.5T320-280Zm120-274-36-35q-11-11-27.5-11T348-588q-11 11-11 28t11 28l104 104q12 12 28 12t28-12l104-104q11-11 11.5-27.5T612-588q-11-11-27.5-11.5T556-589l-36 35v-126q0-17-11.5-28.5T480-720q-17 0-28.5 11.5T440-680v126Zm40 474q-83 0-156-31.5T197-197q-54-54-85.5-127T80-480q0-83 31.5-156T197-763q54-54 127-85.5T480-880q83 0 156 31.5T763-763q54 54 85.5 127T880-480q0 83-31.5 156T763-197q-54 54-127 85.5T480-80Zm0-80q134 0 227-93t93-227q0-134-93-227t-227-93q-134 0-227 93t-93 227q0 134 93 227t227 93Zm0-320Z",
      },
      {
        name: "Any screen",
        text: "Phones, tablets, and foldables, with a list and a mail pane side by side on large screens. Light and dark themes, with Material You colors on Android 12 and later.",
        icon: "M140-160q-25 0-42.5-17.5T80-220q0-25 17.5-42.5T140-280h20v-440q0-33 23.5-56.5T240-800h560q17 0 28.5 11.5T840-760q0 17-11.5 28.5T800-720H240v440h180q25 0 42.5 17.5T480-220q0 25-17.5 42.5T420-160H140Zm460 0q-17 0-28.5-11.5T560-200v-400q0-17 11.5-28.5T600-640h240q17 0 28.5 11.5T880-600v400q0 17-11.5 28.5T840-160H600Zm40-120h160v-280H640v280Zm0 0h160-160Z",
      },
    ],
    aside: [
      "Velin is alpha software. Its new features are not yet checked against a live account. Do not use it as your main mail app yet. See the ",
      { text: "roadmap", href: "file:ROADMAP.md" },
      " for what works now.",
    ],
  },
  privacy: null,
  install: [
    "Open the file. If Android asks, allow installs from your browser or file manager.",
    "Open Velin and sign in with your Tuta address and password. If your account uses two-factor authentication, enter the code from your authenticator app.",
  ],
  closing: "Read your Tuta mail on Android.",
  footer: {
    license: ["Velin is free software under the ", { text: "GNU General Public License, version 3", href: "file:LICENSE" }, "."],
    links: [
      { text: "Source code", href: "repo:" },
      { text: "Roadmap", href: "file:ROADMAP.md" },
      { text: "All releases", href: "repo:releases" },
    ],
    credits: [
      ["Velin is an independent project. It is not affiliated with, endorsed by, or connected to Tuta GmbH."],
      [
        "Typeface: Google Sans Flex, ",
        { text: "SIL Open Font License 1.1", href: "file:site/app/fonts/OFL.txt" },
        ".",
      ],
    ],
  },
};
