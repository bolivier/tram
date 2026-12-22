(ns ^:public tram.sse
  "Server sent events: a handler returns `:stream`, and this namespace turns the
  events it produces into a `text/event-stream` response.

  An server-sent-event has 2 parts. An event name, and it's data.
  The data is a Rhizome-understood directive. 

  Each event is rendered as a partial response through the route's outgoing interceptors.

  `StreamSource` is extended here for a seq. The channel implementation lives in
  `tram.sse.async`, alongside `stream`, so this namespace does not require
  `clojure.core.async`."
  (:require [org.httpkit.server :as hk]
            [reitit.core :as r]
            [rhizome.html :as h]
            [tram.executor :as executor]
            [tram.logging :as log]
            [tram.vars :refer [*current-user* *req* *res*]])
  (:import (java.io InputStream)
           (java.util.concurrent Executors TimeUnit)))

;;;; Events

(defn morph
  "An event that morphs `content`, hiccup or finished html, onto the page."
  [content]
  {:do :dom/morph
   :dom/content content})

(defn remove-element
  "An event that removes the element with `id`."
  [id]
  {:do     :dom/remove
   :dom/id id})

(defn append
  "An event that morphs `content`, hiccup or finished html, onto the page."
  [container-id content]
  {:do :dom/append
   :dom/container-id container-id
   :dom/content content})

(defn render
  "An event that morphs `template`, rendered with `locals`."
  [template locals]
  {:do       :dom/morph
   :template template
   :locals   locals})

(defn add-class
  "An event that adds `classname` to the element with `target-id`."
  [target-id classname]
  {:do :dom/add-class
   :dom/target-id target-id
   :dom/classname classname})

(defn remove-class
  "An event that removes `classname` from the element with `target-id`."
  [target-id classname]
  {:do :dom/remove-class
   :dom/target-id target-id
   :dom/classname classname})

;; [TODO] update this. event should not duplicate :do. Idk what it needs to be
;; rn.
(defn frame
  "One event as a `text/event-stream` frame.

  ~The event name is the command keyword with no leading colon. The data is the
  rest of the command map as edn on one line.~"
  [event]
  (str "event: "
       (subs (str (:do event)) 1)
       "\n"
       "data: "
       (pr-str event)
       "\n\n"))

(defn comment-frame
  "A comment frame. The client discards it, which is what makes it a keep-alive."
  [text]
  (str ": " text "\n\n"))

;;;; Sources

(defprotocol StreamSource
  (drain! [source emit!]
    "Calls `emit!` with each event, in order, until the source is spent.
     Returns when it is. Blocking."))

(extend-protocol StreamSource
  clojure.lang.Seqable
  (drain! [events emit!]
    (doseq [evt (seq events)]
      (emit! evt))))

;;;; Rendering an event

(defn- response-interceptors
  "The route's compiled interceptors, without their `:error` stages so a failed
  render drops the event instead of answering it with an error page.

  The compiled chain on `:result` is what actually ran, unlike the raw
  interceptors on `:data`, which reitit may have replaced."
  [req]
  (->> (get-in req [::r/match :result (:request-method req) :interceptors])
       (filter :leave)
       (map #(dissoc % :error))))

(defn- event-response
  "An event as the response it is: a partial that arrives late."
  [event]
  (let [content (:dom/content event)]
    (cond-> {:status 200
             :locals (:locals event)}
      (string? content) (assoc :html content)
      (and content (not (string? content))) (assoc :hiccup content)
      (:template event) (assoc :template (:template event)))))

(defn- ->html
  "The rendered body as a string. Muuntaja's html encoder may have run, or may
  not have, so this takes either end of it."
  [body req]
  (cond
    (string? body) body
    (nil? body) ""
    (instance? InputStream body) (slurp body)
    :else
    (binding [*req* req]
      (str (h/html {:allow-raw true} body)))))

(defn event-renderer
  "A fn from an event to the same event with `:dom/content` as html.

  Built once per stream from the ctx that opened it, so an event costs the render
  pass and nothing else. Returns nil for an event that fails to render, which
  drops that event and leaves the stream open."
  [ctx]
  (let [req          (:request ctx)
        interceptors (response-interceptors req)
        base         (-> (select-keys ctx [:request :layouts])
                         (assoc ::event true))]
    (fn [event]
      (if-not (or (:dom/content event) (:template event))
        event
        (try
          (let [rendered (executor/run-leaves
                           (assoc base :response (event-response event))
                           interceptors)]
            (when-let [error (:error rendered)]
              (throw error))
            (assoc event
              :dom/content (->html (get-in rendered [:response :body]) req)))
          (catch Throwable t
            (log/event! ::event-render-failed
                        {:data {:event     event
                                :exception t}})
            nil))))))

;;;; The wire

(def ^:private stream-headers
  {"content-type"      "text/event-stream"
   "cache-control"     "no-cache"
   "x-accel-buffering" "no"})

(def ^:private keep-alive-ms
  25000)

(defprotocol EventEmitter
  (send-event! [emitter event]
    "Frames and writes one event. False once closed.")
  (send-comment! [emitter text]
    "Writes a comment frame. False once closed.")
  (close-stream! [emitter]
    "Ends the response."))

(defrecord HttpKitEmitter [channel]
  EventEmitter
  (send-event! [_ event] (hk/send! channel (frame event) false))
  (send-comment! [_ text] (hk/send! channel (comment-frame text) false))
  (close-stream! [_] (hk/close channel)))

(defn- start-keep-alive!
  "A comment frame every 25 seconds, so a proxy does not close an idle stream."
  [emitter]
  (doto (Executors/newSingleThreadScheduledExecutor)
    (.scheduleAtFixedRate #(send-comment! emitter "keep-alive")
                          keep-alive-ms
                          keep-alive-ms
                          TimeUnit/MILLISECONDS)))

(defn drain-stream!
  "Renders, frames, and writes every event `source` produces, then closes.

  Blocking. The transport runs it on a virtual thread; a test runs it against a
  recording emitter with no socket."
  [source emitter render-event]
  (try
    (drain! source
            (fn [event]
              (if-let [rendered (render-event event)]
                (send-event! emitter rendered)
                true)))
    (catch Throwable t
      (log/event! ::stream-failed {:data {:exception t}}))
    (finally (close-stream! emitter))))

(defn- open-stream! [ctx source]
  (let [req (:request ctx)
        render-event (event-renderer ctx)]
    (hk/as-channel req
                   {:on-open
                    (fn [channel]
                      ;; The head carries no body. An empty one writes the
                      ;; terminating chunk, and the client sees a finished
                      ;; response.
                      (hk/send! channel
                                {:status  200
                                 :headers stream-headers}
                                false)
                      (let [emitter    (->HttpKitEmitter channel)
                            keep-alive (start-keep-alive! emitter)]
                        (Thread/startVirtualThread
                          (fn []
                            (binding [*current-user* (:current-user req)
                                      *req*          req
                                      *res*          (:response ctx)]
                              (try
                                (drain-stream! source emitter render-event)
                                (finally (.shutdownNow keep-alive))))))))})))

(def stream-response-interceptor
  "Turns a response carrying `:stream` into a `text/event-stream` response.

  Sits outermost in the render group, so nothing downstream re-renders or
  encodes what it produced."
  {:name  :tram/stream-response
   :leave (fn [ctx]
            (if-let [source (get-in ctx [:response :stream])]
              (assoc ctx :response (open-stream! ctx source))
              ctx))})
