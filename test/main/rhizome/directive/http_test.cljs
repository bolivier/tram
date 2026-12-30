(ns rhizome.directive.http-test
  (:require [cljs.test :refer [async deftest is use-fixtures]]
            [promesa.core :as p]
            [rhizome.behaviors :as behaviors]
            [rhizome.core :as rz]
            [rhizome.directive :refer [execute]]
            rhizome.directive.dom
            [rhizome.directive.http :as sut]
            [rhizome.dom :as dom]
            [rhizome.fake-server :as fake-server]
            [rhizome.mount :as mount]
            [rhizome.signal :as signal]
            [rhizome.test-utils :refer [attach-files! fake-file]])
  (:require-macros [rhizome.macros :refer [with-html with-handler]]))

(use-fixtures :each
              {:after #(some-> (js/document.querySelector
                                 "meta[name=csrf-token]")
                               .remove)})

(defn setup-csrf-env []
  (let [meta-el (js/document.createElement "meta")
        seen    (atom ::pending)]
    (.setAttribute meta-el "name" "csrf-token")
    (.setAttribute meta-el "content" "tok-123")
    (.appendChild js/document.head meta-el)
    (fake-server/use-handlers
      fake-server/server
      (fake-server/make-handlers
        "/http-test/csrf"
        {:post (fn [req]
                 (reset! seen (get-in req [:headers "x-csrf-token"]))
                 {:body [:p "ok"]})
         :get  (fn [req]
                 (reset! seen (get-in req [:headers "x-csrf-token"]))
                 {:body [:p "ok"]})}))
    seen))

(deftest post-sends-csrf-token-test
  (let [seen (setup-csrf-env)]
    (execute {:do       :http/post
              :http/url "/http-test/csrf"})
    (async done
           (p/do (is (eventually (= "tok-123" @seen)))
                 (done)))))

(deftest get-sends-no-csrf-token-test
  (let [seen (setup-csrf-env)]
    (execute {:do       :http/get
              :http/url "/http-test/csrf"})
    (async done
           (p/do (is (eventually (nil? @seen)))
                 (done)))))

(deftest multipart-post-sends-csrf-token-test
  (let [seen (setup-csrf-env)]
    (with-html [form [:form
                      [:input {:name "papers"
                               :type "file"}]
                      [:button {:type "button"}]]]
      (attach-files! (.querySelector form "[type=file]")
                     [(fake-file "visa.txt")])
      (execute {:do       :http/post
                :el       (.querySelector form "button")
                :http/url "/http-test/csrf"})
      (async done
             (p/do (is (eventually (= "tok-123" @seen)))
                   (done))))))

(deftest directive-prevents-default-test
  (fake-server/use-handlers fake-server/server
                            (fake-server/make-handlers
                              "/http-test/prevent-default"
                              {:get (fn [_req] {:body [:p "ok"]})}))
  (let [event (js/Event. "click" #js {:cancelable true})]
    (execute {:do       :http/get
              :http/url "/http-test/prevent-default"
              :event    event})
    (is (.-defaultPrevented event))))

(deftest a-followed-redirect-navigates-instead-of-morphing-test
  (fake-server/use-handlers
    fake-server/server
    (concat (fake-server/make-handlers "/http-test/go"
                                       {:post (fn [_req]
                                                {:body    [:p "redirecting"]
                                                 :headers {"Location"
                                                           "/http-test/landed"}
                                                 :status  303})})
            (fake-server/make-handlers
              "/http-test/landed"
              {:get (fn [_req] {:body [:h1#landed "landed"]})})))
  (let [visited  (atom nil)
        original dom/visit!]
    (set! dom/visit!
          (fn [url]
            (reset! visited url)))
    (execute {:do       :http/post
              :http/url "/http-test/go"})
    (async done
           (p/do (is (eventually (some-> @visited
                                         (.endsWith "/http-test/landed"))))
                 (set! dom/visit! original)
                 (done)))))

(deftest a-form-without-files-still-posts-edn-test
  (let [seen (atom nil)]
    (fake-server/use-handlers fake-server/server
                              (fake-server/make-handlers
                                "/http-test/no-files"
                                {:post (fn [req]
                                         (reset! seen req)
                                         {:body [:p "ok"]})}))
    (with-html [form [:form
                      [:input {:name  "applicant"
                               :value "Ilsa Lund"}]
                      [:button {:type "button"}]]]
      (execute {:do       :http/post
                :el       (.querySelector form "button")
                :http/url "/http-test/no-files"})
      (async done
             (p/do (is (eventually (= {:applicant "Ilsa Lund"} (:body @seen))))
                   (is (= "application/edn"
                          (get-in @seen [:headers "content-type"])))
                   (done))))))

(deftest a-form-with-a-file-posts-multipart-test
  (let [seen (atom nil)]
    (fake-server/use-handlers fake-server/server
                              (fake-server/make-handlers
                                "/http-test/upload"
                                {:post (fn [req]
                                         (reset! seen req)
                                         {:body [:p "ok"]})}))
    (with-html [form [:form
                      [:input {:name  "applicant"
                               :value "Ilsa Lund"}]
                      [:input {:name "papers"
                               :type "file"}]
                      [:button {:type "button"}]]]
      (attach-files! (.querySelector form "[type=file]")
                     [(fake-file "visa.txt")])
      (execute {:do       :http/post
                :el       (.querySelector form "button")
                :http/url "/http-test/upload"})
      (async done
             (p/do (is (eventually (some? @seen)))
                   (is (= "{:applicant \"Ilsa Lund\"}"
                          (get-in @seen [:multipart-params sut/params-part])))
                   (is (= "visa.txt"
                          (get-in @seen
                                  [:multipart-params "papers" :filename])))
                   (p/let [text (.text (get-in @seen
                                               [:multipart-params
                                                "papers"
                                                :tempfile]))]
                     (is (= "letters of transit" text)))
                   (done))))))

(deftest a-directive-body-posts-as-edn-test
  (let [seen (atom nil)]
    (fake-server/use-handlers fake-server/server
                              (fake-server/make-handlers
                                "/http-test/body"
                                {:post (fn [req]
                                         (reset! seen req)
                                         {:body [:p "ok"]})}))
    (execute {:do        :http/post
              :http/url  "/http-test/body"
              :http/body {:applicant "Victor Laszlo"}})
    (async done
           (p/do
             (is (eventually (= {:applicant "Victor Laszlo"} (:body @seen))))
             (is (= "application/edn" (get-in @seen [:headers "content-type"])))
             (done)))))


(deftest request-sets-pending-signal-test
  (behaviors/register! behaviors/on-submit)
  (with-handler [url {:post fake-server/ok-handler}]
    (with-html [form [:form {::rz/on-submit {:do           :http/post
                                             :http/url     url
                                             :http/pending ::saving?}}
                      [:button#submit {:type :submit}]]]
      (mount/mount! form)
      (.click (.querySelector form "#submit"))
      (is (= true (signal/value ::saving?)))
      (async done
             (p/do (is (eventually (= false (signal/value ::saving?))))
                   (signal/retire! ::saving?)
                   (done))))))
