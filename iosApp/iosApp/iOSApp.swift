import SwiftUI
import UIKit
import UserNotifications
import AuthenticationServices
import CryptoKit
import FirebaseCore
import FirebaseMessaging
import ComposeApp

final class NotificationAppDelegate: NSObject, UIApplicationDelegate, UNUserNotificationCenterDelegate, MessagingDelegate {
    private var topicObserver: NSObjectProtocol?

    private var isDebugBuild: Bool {
        let bundleId = Bundle.main.bundleIdentifier ?? ""
        #if DEBUG
        return true
        #else
        return bundleId.hasSuffix(".debug") || bundleId.hasSuffix(".v3")
        #endif
    }

    func application(
        _ application: UIApplication,
        didFinishLaunchingWithOptions launchOptions: [UIApplication.LaunchOptionsKey: Any]? = nil
    ) -> Bool {
        configureFirebase()
        UNUserNotificationCenter.current().delegate = self
        Messaging.messaging().delegate = self
        application.registerForRemoteNotifications()
        if Messaging.messaging().apnsToken != nil {
            fetchAndSyncFcmToken()
        }
        FoundationModelsBridge.register()
        AppleSignInBridge.register()
        GoogleSignInBridge.register()

        topicObserver = NotificationCenter.default.addObserver(
            forName: NSNotification.Name("BibleBiblePushTopicsChanged"),
            object: nil,
            queue: .main
        ) { [weak self] _ in
            self?.syncTopics()
        }
        return true
    }

    private func configureFirebase() {
        if FirebaseApp.app() != nil { return }
        let bundleId = Bundle.main.bundleIdentifier ?? "unknown"
        if isDebugBuild,
           let debugPath = Bundle.main.path(forResource: "GoogleService-Info-Debug", ofType: "plist"),
           let options = FirebaseOptions(contentsOfFile: debugPath) {
            FirebaseApp.configure(options: options)
            #if DEBUG
            print("[Push] Configured Firebase with GoogleService-Info-Debug.plist (bundleId=\(bundleId))")
            #endif
            return
        }
        FirebaseApp.configure()
        #if DEBUG
        print("[Push] Configured Firebase with default GoogleService-Info.plist (bundleId=\(bundleId))")
        #endif
    }

    private func syncTopics() {
        let messaging = Messaging.messaging()
        let enabled = MainViewControllerKt.areIosNotificationsEnabled()
        if enabled {
            for topic in MainViewControllerKt.iosPushTopics(isDebug: isDebugBuild) {
                messaging.subscribe(toTopic: topic)
            }
        } else {
            for topic in MainViewControllerKt.iosAllPushTopics() {
                messaging.unsubscribe(fromTopic: topic)
            }
        }
    }

    private func fetchAndSyncFcmToken() {
        Messaging.messaging().token { [weak self] token, error in
            guard let self else { return }
            if let error {
                #if DEBUG
                print("[Push] FCM token fetch error: \(error.localizedDescription)")
                #endif
                return
            }
            guard let token, !token.isEmpty else { return }
            #if DEBUG
            print("[Push] FCM token ready (len=\(token.count))")
            #endif
            MainViewControllerKt.handleIosPushTokenRefresh(token: token, isDebug: self.isDebugBuild)
            self.syncTopics()
        }
    }

    func application(_ application: UIApplication, didRegisterForRemoteNotificationsWithDeviceToken deviceToken: Data) {
        Messaging.messaging().setAPNSToken(deviceToken, type: isDebugBuild ? .sandbox : .prod)
        #if DEBUG
        print("[Push] APNs token received (bytes=\(deviceToken.count), sandbox=\(isDebugBuild))")
        #endif
        fetchAndSyncFcmToken()
    }

    func application(_ application: UIApplication, didFailToRegisterForRemoteNotificationsWithError error: Error) {
        #if DEBUG
        print("[Push] APNs registration failed: \(error.localizedDescription)")
        #endif
    }

    func messaging(_ messaging: Messaging, didReceiveRegistrationToken fcmToken: String?) {
        guard let token = fcmToken, !token.isEmpty else { return }
        #if DEBUG
        print("[Push] FCM delegate token refreshed (len=\(token.count))")
        #endif
        MainViewControllerKt.handleIosPushTokenRefresh(token: token, isDebug: isDebugBuild)
        syncTopics()
    }

    func userNotificationCenter(
        _ center: UNUserNotificationCenter,
        willPresent notification: UNNotification,
        withCompletionHandler completionHandler: @escaping (UNNotificationPresentationOptions) -> Void
    ) {
        completionHandler([.banner, .list, .sound, .badge])
    }

    func userNotificationCenter(
        _ center: UNUserNotificationCenter,
        didReceive response: UNNotificationResponse,
        withCompletionHandler completionHandler: @escaping () -> Void
    ) {
        let userInfo = response.notification.request.content.userInfo
        MainViewControllerKt.handleIosNotificationTap(userInfo: userInfo)
        completionHandler()
    }
}

@main
struct iOSApp: App {
    @UIApplicationDelegateAdaptor(NotificationAppDelegate.self) private var appDelegate

	var body: some Scene {
		WindowGroup {
			ZStack {
				Color(hex: 0x09111E)
					.ignoresSafeArea(.all)
				ContentView()
			}
		}
	}
}

extension Color {
    init(hex: UInt) {
        let red = Double((hex >> 16) & 0xFF) / 255.0
        let green = Double((hex >> 8) & 0xFF) / 255.0
        let blue = Double(hex & 0xFF) / 255.0
        self.init(red: red, green: green, blue: blue)
    }
}

final class AppleSignInCoordinator: NSObject, ASAuthorizationControllerDelegate, ASAuthorizationControllerPresentationContextProviding {
    private var currentNonce: String?
    private var authController: ASAuthorizationController?
    private var completion: ((String?, String?, String?) -> Void)?

    func start(completion: @escaping (String?, String?, String?) -> Void) {
        self.completion = completion
        let nonce = Self.randomNonce()
        self.currentNonce = nonce
        let request = ASAuthorizationAppleIDProvider().createRequest()
        request.requestedScopes = [.fullName, .email]
        request.nonce = Self.sha256(nonce)

        let controller = ASAuthorizationController(authorizationRequests: [request])
        controller.delegate = self
        controller.presentationContextProvider = self
        self.authController = controller
        controller.performRequests()
    }

    func presentationAnchor(for controller: ASAuthorizationController) -> ASPresentationAnchor {
        Self.activeWindowAnchor()
    }

    func authorizationController(controller: ASAuthorizationController, didCompleteWithAuthorization authorization: ASAuthorization) {
        guard let credential = authorization.credential as? ASAuthorizationAppleIDCredential,
              let tokenData = credential.identityToken,
              let idToken = String(data: tokenData, encoding: .utf8),
              let nonce = currentNonce else {
            #if DEBUG
            print("[Auth][Apple] Missing identityToken or nonce in credential response")
            #endif
            finish(idToken: nil, nonce: nil, error: "Unable to read Apple identity token.")
            return
        }
        #if DEBUG
        print("[Auth][Apple] Received Apple identity token (len=\(idToken.count))")
        #endif
        finish(idToken: idToken, nonce: nonce, error: nil)
    }

    func authorizationController(controller: ASAuthorizationController, didCompleteWithError error: Error) {
        let nsErr = error as NSError
        let underlying = nsErr.userInfo[NSUnderlyingErrorKey] as? NSError
        let message: String
        if let authError = error as? ASAuthorizationError {
            #if DEBUG
            print("[Auth][Apple] ASAuthorizationError domain=\(nsErr.domain) code=\(authError.code.rawValue) underlying=\(underlying?.domain ?? "none"):\(underlying?.code ?? -1) desc=\(authError.localizedDescription)")
            #endif
            if let underlying {
                message = "Apple Sign-In error (\(nsErr.code) / \(underlying.domain) \(underlying.code)): \(underlying.localizedDescription)"
            } else if authError.code == .canceled {
                message = "Sign in with Apple was cancelled."
            } else {
                message = "Apple Sign-In error (\(authError.code.rawValue)): \(authError.localizedDescription)"
            }
        } else {
            #if DEBUG
            print("[Auth][Apple] Error domain=\(nsErr.domain) code=\(nsErr.code) underlying=\(underlying?.domain ?? "none"):\(underlying?.code ?? -1) desc=\(error.localizedDescription)")
            #endif
            if let underlying {
                message = "Apple Sign-In error (\(nsErr.code) / \(underlying.domain) \(underlying.code)): \(underlying.localizedDescription)"
            } else {
                message = error.localizedDescription
            }
        }
        finish(idToken: nil, nonce: nil, error: message)
    }

    private func finish(idToken: String?, nonce: String?, error: String?) {
        DispatchQueue.main.async {
            self.authController = nil
            self.completion?(idToken, nonce, error)
            self.completion = nil
        }
    }

    static func activeWindowAnchor() -> ASPresentationAnchor {
        let scenes = UIApplication.shared.connectedScenes.compactMap { $0 as? UIWindowScene }
        let activeScenes = scenes.filter { $0.activationState == .foregroundActive }
        let windows = (activeScenes.isEmpty ? scenes : activeScenes).flatMap { $0.windows }
        return windows.first(where: { $0.isKeyWindow })
            ?? windows.first(where: { !$0.isHidden })
            ?? windows.first
            ?? ASPresentationAnchor()
    }

    private static func sha256(_ input: String) -> String {
        let digest = SHA256.hash(data: Data(input.utf8))
        return digest.map { String(format: "%02x", $0) }.joined()
    }

    private static func randomNonce(length: Int = 32) -> String {
        let charset = Array("0123456789ABCDEFGHIJKLMNOPQRSTUVWXYZabcdefghijklmnopqrstuvwxyz-._")
        var result = ""
        var remaining = length
        while remaining > 0 {
            var randomByte: UInt8 = 0
            let status = SecRandomCopyBytes(kSecRandomDefault, 1, &randomByte)
            if status == errSecSuccess, Int(randomByte) < charset.count {
                result.append(charset[Int(randomByte)])
                remaining -= 1
            } else if status != errSecSuccess {
                result.append(charset[Int.random(in: 0..<charset.count)])
                remaining -= 1
            }
        }
        return result
    }
}

enum AppleSignInBridge {
    private static var activeCoordinator: AppleSignInCoordinator?

    static func register() {
        MainViewControllerKt.registerIosAppleSignInBridge { callback in
            DispatchQueue.main.async {
                let coordinator = AppleSignInCoordinator()
                activeCoordinator = coordinator
                coordinator.start { idToken, rawNonce, error in
                    callback(idToken, rawNonce, error)
                    activeCoordinator = nil
                }
            }
        }
    }
}

final class GoogleSignInCoordinator: NSObject, ASWebAuthenticationPresentationContextProviding {
    private var authSession: ASWebAuthenticationSession?
    private var completion: ((String?, String?) -> Void)?

    private static let clientIdsByBundle: [String: String] = [
        "email.kevinphillips.biblebible.v3": "687901748717-jovu5kb4m60434vjgn4tnm2q3v36cv69.apps.googleusercontent.com",
        "email.kevinphillips.biblebible.debug": "687901748717-j6et7p1s7o2o85ill5iitd8e9dcdlams.apps.googleusercontent.com",
        "email.kevinphillips.biblebible": "687901748717-h4mlqoaktckm2u3q96p8k4bcdsienjct.apps.googleusercontent.com",
    ]

    func start(passedClientId: String, completion: @escaping (String?, String?) -> Void) {
        self.completion = completion
        let bundleId = Bundle.main.bundleIdentifier ?? "email.kevinphillips.biblebible.v3"
        let trimmedPassed = passedClientId.trimmingCharacters(in: .whitespacesAndNewlines)
        let iosClientId = Self.clientIdsByBundle[bundleId]
            ?? (trimmedPassed.isEmpty ? "687901748717-jovu5kb4m60434vjgn4tnm2q3v36cv69.apps.googleusercontent.com" : trimmedPassed)
        let clientPrefix = iosClientId.replacingOccurrences(of: ".apps.googleusercontent.com", with: "")
        let callbackScheme = "com.googleusercontent.apps.\(clientPrefix)"
        let redirectUri = "\(callbackScheme):/oauth2redirect/google"
        let codeVerifier = Self.randomUrlSafeString(length: 64)
        let codeChallenge = Self.base64UrlSha256(codeVerifier)
        let expectedState = Self.randomUrlSafeString(length: 24)

        var components = URLComponents(string: "https://accounts.google.com/o/oauth2/v2/auth")
        components?.queryItems = [
            URLQueryItem(name: "client_id", value: iosClientId),
            URLQueryItem(name: "redirect_uri", value: redirectUri),
            URLQueryItem(name: "response_type", value: "code"),
            URLQueryItem(name: "scope", value: "openid email profile"),
            URLQueryItem(name: "code_challenge", value: codeChallenge),
            URLQueryItem(name: "code_challenge_method", value: "S256"),
            URLQueryItem(name: "state", value: expectedState),
        ]
        guard let authUrl = components?.url else {
            finish(token: nil, error: "Unable to build Google Sign-In URL.")
            return
        }

        #if DEBUG
        print("[Auth][Google] Starting OAuth web auth (bundle=\(bundleId), client=\(iosClientId))")
        #endif
        let session = ASWebAuthenticationSession(url: authUrl, callbackURLScheme: callbackScheme) { [weak self] callbackURL, error in
            guard let self else { return }
            if let error {
                #if DEBUG
                print("[Auth][Google] ASWebAuthenticationSession error: \(error.localizedDescription)")
                #endif
                if let asErr = error as? ASWebAuthenticationSessionError, asErr.code == .canceledLogin {
                    self.finish(token: nil, error: "Google Sign-In cancelled.")
                } else {
                    self.finish(token: nil, error: error.localizedDescription)
                }
                return
            }
            guard let callbackURL,
                  let parsed = URLComponents(url: callbackURL, resolvingAgainstBaseURL: false) else {
                self.finish(token: nil, error: "Invalid Google Sign-In callback URL.")
                return
            }
            let pairs = (parsed.queryItems ?? []).compactMap { item in
                item.value.map { (item.name, $0) }
            }
            let items = Dictionary(pairs, uniquingKeysWith: { first, _ in first })
            if let errMsg = items["error"] {
                #if DEBUG
                print("[Auth][Google] OAuth callback error=\(errMsg)")
                #endif
                self.finish(token: nil, error: "Google Sign-In error: \(errMsg)")
                return
            }
            guard items["state"] == expectedState, let code = items["code"], !code.isEmpty else {
                #if DEBUG
                print("[Auth][Google] Missing code or mismatched state in callback")
                #endif
                self.finish(token: nil, error: "Google Sign-In verification failed.")
                return
            }
            self.exchangeCodeForIdToken(
                code: code,
                clientId: iosClientId,
                redirectUri: redirectUri,
                codeVerifier: codeVerifier
            )
        }
        session.presentationContextProvider = self
        session.prefersEphemeralWebBrowserSession = false
        self.authSession = session
        if !session.start() {
            #if DEBUG
            print("[Auth][Google] ASWebAuthenticationSession.start() returned false")
            #endif
            finish(token: nil, error: "Unable to start Google Sign-In browser session.")
        }
    }

    private static func formUrlEncode(_ raw: String) -> String {
        let allowed = CharacterSet(charactersIn: "ABCDEFGHIJKLMNOPQRSTUVWXYZabcdefghijklmnopqrstuvwxyz0123456789-._~")
        return raw.addingPercentEncoding(withAllowedCharacters: allowed) ?? raw
    }

    private func exchangeCodeForIdToken(
        code: String,
        clientId: String,
        redirectUri: String,
        codeVerifier: String
    ) {
        guard let tokenUrl = URL(string: "https://oauth2.googleapis.com/token") else {
            finish(token: nil, error: "Invalid Google token URL.")
            return
        }
        let bodyPairs: [(String, String)] = [
            ("code", code),
            ("client_id", clientId),
            ("redirect_uri", redirectUri),
            ("code_verifier", codeVerifier),
            ("grant_type", "authorization_code"),
        ]
        let formString = bodyPairs
            .map { "\(Self.formUrlEncode($0.0))=\(Self.formUrlEncode($0.1))" }
            .joined(separator: "&")
        var request = URLRequest(url: tokenUrl)
        request.httpMethod = "POST"
        request.setValue("application/x-www-form-urlencoded", forHTTPHeaderField: "Content-Type")
        request.httpBody = formString.data(using: .utf8)

        URLSession.shared.dataTask(with: request) { [weak self] data, response, error in
            guard let self else { return }
            if let error {
                #if DEBUG
                print("[Auth][Google] Token POST error: \(error.localizedDescription)")
                #endif
                self.finish(token: nil, error: error.localizedDescription)
                return
            }
            let statusCode = (response as? HTTPURLResponse)?.statusCode ?? 0
            guard let data,
                  let json = try? JSONSerialization.jsonObject(with: data) as? [String: Any] else {
                #if DEBUG
                print("[Auth][Google] Token POST invalid JSON HTTP \(statusCode)")
                #endif
                self.finish(token: nil, error: "Invalid Google token response (HTTP \(statusCode)).")
                return
            }
            if let idToken = json["id_token"] as? String, !idToken.isEmpty {
                #if DEBUG
                print("[Auth][Google] Token POST succeeded (idToken len=\(idToken.count))")
                #endif
                self.finish(token: idToken, error: nil)
            } else {
                let errCode = json["error"] as? String ?? "unknown"
                let errDesc = (json["error_description"] as? String)
                    ?? errCode
                #if DEBUG
                print("[Auth][Google] Token POST failed HTTP \(statusCode) error=\(errCode) desc=\(errDesc)")
                #endif
                self.finish(token: nil, error: "Google token exchange failed (\(errCode)): \(errDesc)")
            }
        }.resume()
    }

    private func finish(token: String?, error: String?) {
        DispatchQueue.main.async {
            self.authSession = nil
            self.completion?(token, error)
            self.completion = nil
        }
    }

    func presentationAnchor(for session: ASWebAuthenticationSession) -> ASPresentationAnchor {
        AppleSignInCoordinator.activeWindowAnchor()
    }

    private static func base64UrlSha256(_ input: String) -> String {
        let digest = SHA256.hash(data: Data(input.utf8))
        return Data(digest).base64EncodedString()
            .replacingOccurrences(of: "+", with: "-")
            .replacingOccurrences(of: "/", with: "_")
            .replacingOccurrences(of: "=", with: "")
    }

    private static func randomUrlSafeString(length: Int) -> String {
        let charset = Array("ABCDEFGHIJKLMNOPQRSTUVWXYZabcdefghijklmnopqrstuvwxyz0123456789-._~")
        var result = ""
        while result.count < length {
            var byte: UInt8 = 0
            let status = SecRandomCopyBytes(kSecRandomDefault, 1, &byte)
            let idx = status == errSecSuccess ? Int(byte) % charset.count : Int.random(in: 0..<charset.count)
            result.append(charset[idx])
        }
        return result
    }
}

enum GoogleSignInBridge {
    private static var activeCoordinator: GoogleSignInCoordinator?

    static func register() {
        MainViewControllerKt.registerIosGoogleSignInBridge { clientId, callback in
            DispatchQueue.main.async {
                let coordinator = GoogleSignInCoordinator()
                activeCoordinator = coordinator
                coordinator.start(passedClientId: clientId) { idToken, error in
                    callback(idToken, error)
                    activeCoordinator = nil
                }
            }
        }
    }
}
