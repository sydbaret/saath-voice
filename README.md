# Saath · साथ · সাথী

**A multilingual Android app and voice assistant for everyday phone tasks.**

Calling family should be as simple as saying a name. Saath is for people who know what they want to do on their phone but find English menus or unfamiliar screens hard to navigate.

## One task, two ways to get there

- **In the app**, choose a language, save the names your family uses at home and review what Saath can do. Large, visible controls let you confirm a call or stop it with a tap.
- **By voice**, tap the home-screen microphone or Quick Settings tile and say what you need. Saath opens the app in front of you, looks for the right contact and asks before calling. You can answer aloud or tap the screen.

Use whichever feels easier at each step. The microphone listens only when you start a request or respond to a prompt.

## A family call in two languages

| Step | हिन्दी · Hindi | বাংলা · Bengali |
|---|---|---|
| Ask for a video call | रिशु को वीडियो कॉल करो। | রিশুকে ভিডিও কল করো। |
| Saath checks the name | रिशु को वीडियो कॉल करूँ? | রিশুকে ভিডিও কল করব? |
| Confirm | हाँ | হ্যাঁ |
| Cancel | नहीं | না |

If the name is unclear or the chat changes before confirmation, Saath is designed to stop. You can also ask it to find a chat without making a call.

## Everyday tasks

- Find a saved WhatsApp contact by name or nickname.
- Start a WhatsApp voice or video call after confirmation.
- Open the photo picker. You choose the photo, check the recipient and tap **Send** in WhatsApp.
- Open the camera, Google Maps, Google Photos or YouTube.

## Language support

Hindi and Bengali are the first languages in the prototype. It includes spoken commands, voice replies and on-screen prompts in both languages. Some setup instructions are still in English.

The goal is to support more Indian languages across the **whole experience**. For each language, that means translating the app’s controls and guidance, recognizing everyday speech and family nicknames, and testing spoken confirmations, cancellations and error messages with native speakers.

## How it works

The prototype uses Android speech services by default. An optional Sarvam integration uses **Saaras v4** to transcribe requests and replies, and **Bulbul v3** to read back the contact’s name and call type. This mode currently requires a computer connected over USB. Short voice clips and confirmation text go to Sarvam through the computer.

WhatsApp navigation requires explicit permission to use an Android Accessibility Service. Saath follows a limited set of steps on the visible screen. It does not handle payments, PINs or one-time passwords.

## Project status

Saath is an early prototype for the **Sarvam Year-End Hackathon · Call Family More** track. The Android build and local tests pass. Live speech recognition and WhatsApp navigation still need end-to-end testing on a physical phone.
