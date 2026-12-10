(ns tram.e2e.harness
  "A real Tram server and a real browser, shared across the e2e suite."
  (:require [clojure.string :as str]
            [clojure.test :as t]
            [e2e-app.routes :as app-routes]
            [e2e-app.state :as state]
            [org.httpkit.server :as hk]
            [reitit.http :as http]
            [reitit.ring :as ring]
            [tram.executor :as executor]
            [tram.html :as html]
            [tram.routes :as tr])
  (:import (com.microsoft.playwright Browser
                                     BrowserContext
                                     BrowserType$LaunchOptions
                                     Locator
                                     Locator$GetAttributeOptions
                                     Locator$TextContentOptions
                                     Page
                                     Page$GetByLabelOptions
                                     Page$GetByRoleOptions
                                     Page$GetByTextOptions
                                     Playwright)
           (com.microsoft.playwright.options AriaRole)
           (java.nio.file Paths)))

(defn- page-wrapper [body]
  [:html
   [:head
    [:script {:defer true
              :src   "/js/rhizome.js"}]
    (tr/csrf-meta-tag)]
   [:body
    body]])

(defonce ^:private router
  (delay (tr/tram-router
           app-routes/routes
           {:data {:coercion     tr/coercion
                   :interceptors [(tr/format-interceptor)
                                  (tr/exception-interceptor)
                                  (tr/wire-format)
                                  (tr/security {:secret "e2e-csrf-secret"})
                                  (tr/render {:page-wrapper page-wrapper})]}})))

(defn- app []
  (http/ring-handler @router
                     (ring/create-default-handler)
                     {:executor executor/executor}))

(defn- on-shutdown [f]
  (.addShutdownHook (Runtime/getRuntime) (Thread. ^Runnable f)))

(defonce ^:private server
  (delay (let [server (hk/run-server (app)
                                     {:port 0
                                      :legacy-return-value? false})]
           (on-shutdown #(hk/server-stop! server))
           server)))

(defn- launch-options []
  (let [chrome-path (System/getenv "CHROME_PATH")]
    (cond-> (BrowserType$LaunchOptions.)
      chrome-path (.setExecutablePath (Paths/get chrome-path
                                                 (make-array String 0))))))

(defonce ^:private browser
  (delay (let [playwright (Playwright/create)
               browser    (.launch (.chromium playwright) (launch-options))]
           (on-shutdown #(do (.close browser)
                             (.close playwright)))
           browser)))

(defn with-fresh-state
  "A fixture giving each test empty app state."
  [f]
  (state/reset-db!)
  (f))

(defn new-context ^BrowserContext []
  (.newContext ^Browser @browser))

(defmacro with-page
  "Binds `page-binding` to a fresh browser page for the body, closing it after."
  [[page-binding] & body]
  `(with-open [context# (new-context)]
     (let [~page-binding (.newPage context#)]
       ~@body)))

(defn visit!
  "Loads a path, or a route by name with optional path params."
  ([page path-or-route]
   (visit! page path-or-route {}))
  ([^Page page path-or-route params]
   (let [path (if (keyword? path-or-route)
                (html/make-path @router path-or-route params)
                path-or-route)]
     (when-not (string? path)
       (throw (ex-info (str "No route named " path-or-route)
                       {:route  path-or-route
                        :params params})))
     (.navigate page (str "http://localhost:" (hk/server-port @server) path)))))

(defn- aria-role [role]
  (AriaRole/valueOf (-> (name role)
                        (str/replace "-" "_")
                        str/upper-case)))

(defn get-by-role
  "The element with ARIA `role`, such as `:button`, optionally matching its
  accessible `:name` exactly."
  ([page role]
   (get-by-role page role {}))
  ([^Page page role {role-name :name}]
   (.getByRole page
               (aria-role role)
               (cond-> (Page$GetByRoleOptions.)
                 role-name (-> (.setName role-name)
                               (.setExact true))))))

(defn get-by-label
  "The form control whose label is exactly `label`."
  [^Page page ^String label]
  (.getByLabel page label (.setExact (Page$GetByLabelOptions.) true)))

(defn get-by-text
  "The element whose text is exactly `text`."
  [^Page page ^String text]
  (.getByText page text (.setExact (Page$GetByTextOptions.) true)))

(defn select
  "The element matching CSS `selector`, for elements no accessible query finds."
  [^Page page ^String selector]
  (.locator page selector))

(def ^:private read-timeout-ms
  100)

(defn present? [^Locator locator]
  (pos? (.count locator)))

(defn text
  "The text content of `locator`'s element, or nil when it is absent."
  [^Locator locator]
  (when (present? locator)
    (.textContent locator
                  (.setTimeout (Locator$TextContentOptions.) read-timeout-ms))))

(defn attribute
  "The value of attribute `attr` on `locator`'s element, or nil when the element
  or the attribute is absent."
  [^Locator locator attr]
  (when (present? locator)
    (.getAttribute locator
                   (name attr)
                   (.setTimeout (Locator$GetAttributeOptions.)
                                read-timeout-ms))))

(defmethod t/assert-expr 'eventually
  [msg form]
  (let [[_
         pred
         &
         {:keys [timeout interval]
          :or   {timeout  2000
                 interval 50}}]
        form]
    `(let [deadline# (+ (System/currentTimeMillis) ~timeout)]
       (loop []
         (if (or (try
                   ~pred
                   (catch Throwable _#
                     false))
                 (>= (System/currentTimeMillis) deadline#))
           (t/is ~pred ~msg)
           (do (Thread/sleep ~interval)
               (recur)))))))
