(ns rhizome.directive.dom-test
  (:require [cljs.test :refer [deftest is]]
            [rhizome.directive :refer [execute]]
            rhizome.directive.dom
            [rhizome.dom :as dom]))

(deftest dom-navigate-visits-its-url-test
  (let [visited  (atom nil)
        original dom/visit!]
    (set! dom/visit!
          (fn [url]
            (reset! visited url)))
    (try
      (execute {:do      :dom/navigate
                :dom/url "/somewhere"})
      (is (= "/somewhere" @visited))
      (finally (set! dom/visit! original)))))
