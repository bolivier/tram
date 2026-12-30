(ns rhizome.directive.http
  (:require [clojure.string :as str]
            [rhizome.directive :refer [execute]]
            [rhizome.dom :as dom]
            [rhizome.signal :as signal]
            [rhizome.sse :as sse]))

(def params-part
  "The multipart part carrying a form's non-file fields as edn."
  "rhizome-params")

(defn form-data
  "A form's fields as one edn part plus one part per selected file."
  [form files]
  (let [data (js/FormData.)]
    (.append data params-part (pr-str (dom/form->map form)))
    (doseq [[control-name control-files] files
            file control-files]
      (.append data (name control-name) file))
    data))

(defn request-body
  "The form `el` belongs to, as `{:body _ :content-type _}`.

  Fields alone go as edn. A form carrying files goes as multipart instead,
  with the fields still edn in one part, because a `File` has no edn
  representation. A `FormData` sets its own content type, boundary included,
  so that case reports none. An element outside a form sends no body."
  [el]
  (when-let [form (some-> el
                          dom/closest-form)]
    (let [files (dom/form->files form)]
      (if (empty? files)
        {:body         (pr-str (dom/form->map form))
         :content-type "application/edn"}
        {:body (form-data form files)}))))

(defn content-type
  "The response's media type, without its parameters."
  [response]
  (-> (.. response -headers (get "content-type"))
      (or "")
      (str/split ";")
      first
      str/trim))

(defn handle-response
  "Reads a response the way its content type says to.

  Any endpoint can stream, because the response decides and not the element.
  A followed redirect becomes a full page load, so a handler answers a
  rhizome post with the same 303 it answers a plain form post with."
  [response]
  (cond
    (.-redirected response)
    (execute {:do      :dom/navigate
              :dom/url (.-url response)})

    (= "text/event-stream" (content-type response))
    (sse/consume! response execute)

    :else
    (-> (.text response)
        (.then (fn [html]
                 (execute {:do :dom/morph
                           :dom/content html}))))))

(defn execute-http [{:keys
                     [http/method http/url http/pending http/body event el]

                     :as _directive}]
  (when event
    (.preventDefault event))
  (let [{:keys [body content-type]} (when (not= :get method)
                                      (if (some? body)
                                        {:body         (pr-str body)
                                         :content-type "application/edn"}
                                        (request-body el)))
        token  (when (not= :get method)
                 (dom/csrf-token))
        params (cond-> {:method  (str/upper-case (name method))
                        :headers (cond-> {"rhizome-request" "true"}
                                   content-type (assoc "content-type"
                                                  content-type)
                                   token        (assoc "x-csrf-token" token))}
                 body (assoc :body body))]
    (when pending
      (signal/put! pending true))
    (-> (js/fetch url (clj->js params))
        (.then handle-response)
        (.finally (fn [_]
                    (when pending
                      (signal/put! pending false)))))))

(defmethod execute :http/get
  [directive]
  (execute-http (assoc directive :http/method :get)))

(defmethod execute :http/post
  [directive]
  (execute-http (assoc directive :http/method :post)))

(defmethod execute :http/patch
  [directive]
  (execute-http (assoc directive :http/method :patch)))
