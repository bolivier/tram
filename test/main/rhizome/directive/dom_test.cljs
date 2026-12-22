(ns rhizome.directive.dom-test
  (:require [cljs.test :refer [deftest is]]
            [rhizome.directive :refer [execute]]
            rhizome.directive.dom
            [rhizome.dom :as dom]
            [rhizome.test-utils :refer [create-html-root]]))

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

(deftest dom-add-class-adds-the-class-test
  (let [el (create-html-root [:div#add-class-target {:class "card"}])]
    (try
      (execute {:do :dom/add-class
                :dom/target-id "add-class-target"
                :dom/classname "active"})
      (is (= ["card" "active"] (vec (array-seq (.-classList el)))))
      (finally (.remove el)))))

(deftest dom-remove-class-removes-the-class-test
  (let [el (create-html-root [:div#remove-class-target {:class "card active"}])]
    (try
      (execute {:do :dom/remove-class
                :dom/target-id "remove-class-target"
                :dom/classname "active"})
      (is (= ["card"] (vec (array-seq (.-classList el)))))
      (finally (.remove el)))))
