(ns rhizome.directive.http-test
  (:require [cljs.test :refer [async deftest is]]
            [promesa.core :as p]
            [rhizome.directive :refer [execute]]
            rhizome.directive.dom
            [rhizome.directive.http :as sut]
            [rhizome.dom :as dom]
            [rhizome.fake-server :as fake-server]
            [rhizome.test-utils :refer [attach-files! fake-file]])
  (:require-macros [rhizome.macros :refer [with-html]]))

(deftest a-post-carries-the-csrf-token-from-the-meta-tag-test
  (let [meta-el (js/document.createElement "meta")
        seen    (atom nil)]
    (.setAttribute meta-el "name" "csrf-token")
    (.setAttribute meta-el "content" "tok-123")
    (.appendChild js/document.head meta-el)
    (fake-server/use-handlers
      fake-server/server
      (fake-server/make-handlers
        "/http-test/csrf"
        {:post (fn [req]
                 (reset! seen (get-in req [:headers "x-csrf-token"]))
                 {:body [:p "ok"]})}))
    (execute {:do       :http/post
                  :http/url "/http-test/csrf"})
    (async done
           (p/do (is (eventually (= "tok-123" @seen)))
                 (.remove meta-el)
                 (done)))))

(deftest a-get-carries-no-csrf-token-test
  (let [meta-el (js/document.createElement "meta")
        seen    (atom ::pending)]
    (.setAttribute meta-el "name" "csrf-token")
    (.setAttribute meta-el "content" "tok-123")
    (.appendChild js/document.head meta-el)
    (fake-server/use-handlers
      fake-server/server
      (fake-server/make-handlers
        "/http-test/csrf-get"
        {:get (fn [req]
                (reset! seen (get-in req [:headers "x-csrf-token"]))
                {:body [:p "ok"]})}))
    (execute {:do       :http/get
                  :http/url "/http-test/csrf-get"})
    (async done
           (p/do (is (eventually (nil? @seen)))
                 (.remove meta-el)
                 (done)))))

(deftest an-http-directive-lets-its-event-reach-ancestors-test
  (let [seen  (atom false)
        heard (atom false)]
    (fake-server/use-handlers fake-server/server
                              (fake-server/make-handlers
                                "/http-test/propagate"
                                {:get (fn [_req]
                                        (reset! seen true)
                                        {:body [:p "ok"]})}))
    (with-html [root [:div [:button]]]
               (let [button (.querySelector root "button")
                     event  (js/Event. "click"
                                       #js {:bubbles    true
                                            :cancelable true})]
                 (.addEventListener root
                                    "click"
                                    #(reset! heard true))
                 (.addEventListener button
                                    "click"
                                    #(execute
                                       {:do       :http/get
                                        :http/url "/http-test/propagate"
                                        :event    %}))
                 (.dispatchEvent button event)
                 (is @heard)
                 (is (.-defaultPrevented event))))
    (async done
           (p/do (is (eventually @seen))
                 (done)))))

(deftest a-followed-redirect-navigates-instead-of-morphing-test
  (fake-server/use-handlers
    fake-server/server
    (concat (fake-server/make-handlers
              "/http-test/go"
              {:post (fn [_req]
                       {:body    [:p "redirecting"]
                        :headers {"Location" "/http-test/landed"}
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
                 (set! dom/visit!
                       original)
                 (done)))))

(deftest a-form-without-files-still-posts-edn-test
  (let [seen (atom nil)]
    (fake-server/use-handlers fake-server/server
                              (fake-server/make-handlers
                                "/http-test/no-files"
                                {:post (fn [req]
                                         (reset! seen req)
                                         {:body [:p "ok"]})}))
    (with-html [form
                [:form
                 [:input {:name  "applicant"
                          :value "Ilsa Lund"}]
                 [:button {:type "button"}]]]
               (execute {:do       :http/post
                             :el       (.querySelector form "button")
                             :http/url "/http-test/no-files"})
               (async done
                      (p/do (is (eventually (= {:applicant "Ilsa Lund"}
                                               (:body @seen))))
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
    (with-html
      [form
       [:form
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

(deftest a-multipart-post-still-carries-the-csrf-token-test
  (let [meta-el (js/document.createElement "meta")
        seen    (atom nil)]
    (.setAttribute meta-el "name" "csrf-token")
    (.setAttribute meta-el "content" "tok-123")
    (.appendChild js/document.head meta-el)
    (fake-server/use-handlers
      fake-server/server
      (fake-server/make-handlers
        "/http-test/upload-csrf"
        {:post (fn [req]
                 (reset! seen (get-in req [:headers "x-csrf-token"]))
                 {:body [:p "ok"]})}))
    (with-html [form
                [:form
                 [:input {:name "papers"
                          :type "file"}]
                 [:button {:type "button"}]]]
               (attach-files! (.querySelector form "[type=file]")
                              [(fake-file "visa.txt")])
               (execute {:do       :http/post
                             :el       (.querySelector form "button")
                             :http/url "/http-test/upload-csrf"})
               (async done
                      (p/do (is (eventually (= "tok-123" @seen)))
                            (.remove meta-el)
                            (done))))))
