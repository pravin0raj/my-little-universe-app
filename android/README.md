# My Little Universe Android wrapper

This is a separate Android launcher project. It does not modify the existing website files.

The app opens the existing HTTPS website in an Android Custom Tab. This keeps the website's current HTML/CSS/JavaScript unchanged and uses the user's normal browser session for Google Identity Services and the Google Drive authorization redirect.

## Build

Run the GitHub Actions workflow **Build My Little Universe APK**. The first CI build creates a debug-signed APK as a test install.

## Important

- Internet access is required.
- Chrome or another browser that supports Custom Tabs should be installed.
- Google sign-in and Drive authorization must be tested on a real Android phone.
- A debug APK is for testing, not Play Store distribution. A permanent release keystore should be configured as protected GitHub Actions secrets before producing stable release updates.
